package com.jjas.tools.phone.voice

import android.content.Context
import java.text.Normalizer

/**
 * Bank notices read in your headphones: purchases, payments, deposits, transfers. Promotions,
 * security codes and anything unclear are skipped (better to miss one than to read an ad).
 * Same rules as voice notes: only with headphones, never during a call. Nothing is logged. Kept only on
 * the phone: the day's total (night summary) and each movement (bank, store, amount) until you confirm or
 * discard it in Al Día's night review.
 */
object BankNotes {
    private const val PREFS = "bank"

    /** Package → how its name is said. */
    val BANKS = mapOf(
        "com.nu.production" to "Nu",
        "mx.bancosantander.supermovil" to "Santander",
        "mx.com.bancoazteca.bazdigitalmovil" to "Banco Azteca",
        "mx.klar.app" to "Klar",
        "mx.openbank.modelbank" to "Openbank",
        "ai.powerup.stori" to "Stori",
        "com.mercadopago.wallet" to "Mercado Pago",
        "com.dididinero.app" to "DiDi",
        "dif.tech.plata" to "Plata",
        "com.finsusapp.msantana.dimmerdevelopment" to "Finsus",
        "com.gbm.app" to "GBM",
        "mx.weex.ss" to "Weex",
    )

    @Volatile var enabled = true
        private set

    /** Keep each movement for Al Día's night review (separate from reading them aloud). */
    @Volatile var collect = true
        private set

    fun load(ctx: Context) {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        enabled = p.getBoolean("enabled", true); collect = p.getBoolean("collect", true)
    }

    fun setCollect(ctx: Context, on: Boolean) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("collect", on).apply()
        collect = on
    }

    fun setEnabled(ctx: Context, on: Boolean) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", on).apply()
        enabled = on
    }

    private var lastKey = ""
    private var lastAt = 0L

    /** From the listener: speaks it if it's a movement (banks repost the same notice: once per 3 min). */
    fun onPosted(ctx: Context, pkg: String, title: String, text: String, now: Long) {
        val bank = BANKS[pkg] ?: return
        val say = spoken(bank, title, text) ?: return
        // The night summary only keeps the day's total spent (not the store, not each amount)
        runCatching { com.jjas.tools.phone.brief.Brief.onBank(ctx, pkg, title, text, now) }
        // …and Al Día keeps the movement (store, amount) on the phone until you confirm it at night
        if (collect) com.jjas.tools.phone.money.MoneyDb.capture(ctx, pkg, bank, title, text, now)
        com.jjas.tools.phone.brief.Brief.invalidate()   // «Hoy» counts it next time
        com.jjas.tools.phone.brief.HoyWidget.update(ctx)
        if (!enabled) return
        val key = pkg + say
        synchronized(this) {
            if (key == lastKey && now - lastAt < 180_000) return
            lastKey = key; lastAt = now
        }
        VoiceNotes.say(ctx, say)
    }

    private fun plain(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")

    private val CODE = listOf("codigo", "clave", "nip", "token", "contrasena", "verificacion", "otp", "inicio de sesion", "iniciaste sesion",
        "cvv", "cvc", "autoriza", "3d secure", "3ds", " pin ", "dinamic")
    private val PROMO = listOf("oferta", "promo", "meses sin intereses", "msi", "aprovecha", "descuento", "cashback", "gana ", "ganate",
        "solicita", "preaprobad", "pre-aprobad", "sorteo", "participa", "descubre", "conoce", "invita", "beneficio", "hasta el", "rendimiento",
        "felicidades", "regalo", "cupon", "black friday", "buen fin", "limite de credito", "aumento")
    private val MOVE = listOf("compra", "cargo", "pago", "pagaste", "retiro", "retiraste", "transferencia", "transferiste", "spei",
        "deposito", "depositaron", "depositamos", "recibiste", "te envi", "enviaste", "abono", "domiciliac", "cobro", "reembolso",
        "devolucion", "rechazad", "aprobad", "con tu tarjeta")
    /** Always an ad, whatever else it says. */
    private val AD = listOf("aprovecha", "ganaste", "gana ", "ganate", "sorteo", "participa", "oferta", "promo", "preaprobad", "pre-aprobad",
        "solicita", "felicidades", "cupon", "black friday", "buen fin")
    private val DONE = listOf("compraste", "pagaste", "se realizo", "realizaste", "se aplico", "aplicamos", "abonamos", "depositamos",
        "te depositaron", "recibiste", "retiraste", "transferiste", "enviaste", "compra por", "compra de $", "compra aprobada", "cargo por", "cargo de $")
    private val MONEY = Regex("""\$\s?\d""")

    /** What to say, or null when it isn't a movement. Pure: tested on the computer. */
    fun spoken(bank: String, title: String, text: String): String? {
        val all = "$title. $text"
        val p = plain(all)
        if (CODE.any { it in p }) return null       // never read security codes out loud
        // Ads say «a meses sin intereses» or «cashback» too; a real movement says it happened
        if (AD.any { it in p }) return null
        if (PROMO.any { it in p } && DONE.none { it in p }) return null
        if (!MOVE.any { it in p } || !MONEY.containsMatchIn(all)) return null
        val body = all
            .replace(Regex("""[\p{So}\p{Cf}\uFE0F]"""), "")                                  // emojis, invisible marks
            .replace(Regex("""(?i)(terminaci[oó]n|termina en|con terminaci[oó]n)\s*\*?\s*\d{3,4}"""), "")
            .replace(Regex("""[*•·]+\s?\d{3,4}"""), "")                                     // card digits **1234
            .replace(Regex("""\$\s?([\d,]+)(?:\.(\d{1,2}))?(\s?(MXN|M\.N\.|mxn))?""")) { m ->
                val pesos = m.groupValues[1].replace(",", "").trimStart('0').ifEmpty { "0" }
                val cents = m.groupValues[2].padEnd(2, '0')
                if (cents.isEmpty() || cents == "00") "$pesos pesos" else "$pesos pesos con $cents"
            }
            .replace(Regex("""\s+"""), " ").replace(Regex("""\.\s*\."""), ".").trim().trim('.')
        return "$bank. ${body.take(220)}"
    }
}
