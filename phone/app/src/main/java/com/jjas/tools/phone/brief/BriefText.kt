package com.jjas.tools.phone.brief

import java.text.Normalizer
import java.util.Locale

/**
 * The morning / night summary («Now Brief» hecho en casa): only text, from data already gathered.
 * Pure (no Android) so it's tested on the computer. Anything missing is simply left out.
 */
data class BriefData(
    val night: Boolean,
    // Weather: now + today (morning) or tomorrow (night)
    val nowTemp: Int? = null, val nowCode: Int? = null,
    val code: Int? = null, val max: Int? = null, val min: Int? = null, val rain: Int? = null, val uv: Double? = null,
    val sleepMin: Long? = null,
    val steps: Long? = null, val bikeKmToday: Double = 0.0, val ridesToday: Int = 0,
    val watchBat: Int? = null, val watchAgeMin: Long? = null,
    val phoneBat: Int? = null, val phoneCharging: Boolean = false,
    val bikePct: Int? = null, val bikeKm: Int? = null,
    val cardCents: Int? = null,
    val spendCents: Long = 0, val spendN: Int = 0,
    /** Today's (morning) or tomorrow's (night) events, already «10:00 Dentista» / «Cumpleaños» (all day). */
    val agenda: List<String> = emptyList(),
    // For the «Hoy» screen (and a line or two of the text)
    val aqi: Int? = null,                         // US AQI now
    val sunrise: String? = null, val sunset: String? = null,
    val hours: List<Hour> = emptyList(),          // next hours, every 3
    val sleepAvgMin: Long? = null, val stepsAvg: Long? = null,
    val weekSpendCents: Long = 0, val limitCents: Long = 0,
    /** The weather is an old one (the service didn't answer): how many minutes ago it came. */
    val weatherAgeMin: Long? = null,
    val earBat: Int? = null, val earAgeMin: Long? = null,
    /** Movements from bank notices waiting for the night review in Al Día. */
    val pendingN: Int = 0,
)

data class Hour(val hour: Int, val temp: Int, val rain: Int?)   // rain null = the service doesn't say

object BriefText {
    private val US = Locale.US

    /** Open-Meteo weather codes (WMO) in words. */
    fun sky(code: Int?): String? = when (code) {
        null -> null
        0 -> "despejado"
        1, 2 -> "medio nublado"
        3 -> "nublado"
        45, 48 -> "con niebla"
        in 51..57 -> "con llovizna"
        in 61..67 -> "con lluvia"
        in 71..77 -> "con nieve"
        in 80..82 -> "con chubascos"
        in 95..99 -> "con tormenta"
        else -> null
    }

    /** US AQI in words (same bands as the CDMX air index uses for colors). */
    fun aqiLabel(a: Int?): String? = when {
        a == null -> null
        a <= 50 -> "buena"
        a <= 100 -> "aceptable"
        a <= 150 -> "mala para sensibles"
        a <= 200 -> "mala"
        a <= 300 -> "muy mala"
        else -> "extremadamente mala"
    }

    /** «+30 min» / «−12 %» against your week, or null without enough data. */
    fun vsWeek(now: Long?, avg: Long?, minutes: Boolean): String? {
        if (now == null || avg == null || avg <= 0) return null
        if (minutes) {
            val d = now - avg
            if (Math.abs(d) < 5) return "igual que tu semana"
            return (if (d > 0) "$d min más" else "${-d} min menos") + " que tu semana"
        }
        val pct = Math.round((now - avg) * 100.0 / avg).toInt()
        if (Math.abs(pct) < 3) return "igual que tu semana"
        return (if (pct > 0) "$pct % más" else "${-pct} % menos") + " que tu semana"
    }

    fun money(cents: Long) = "$" + String.format(US, "%,.2f", cents / 100.0)

    /** Title + lines. */
    fun build(d: BriefData): Pair<String, List<String>> {
        val lines = mutableListOf<String>()
        if (!d.night) {
            weather(d, today = true)?.let { lines += it }
            agenda(d)?.let { lines += it }
            d.sleepMin?.takeIf { it >= 60 }?.let { lines += "Dormiste ${it / 60} h ${it % 60} min." }
            pilas(d, onlyLow = false)?.let { lines += it }
            if (d.limitCents > 0) lines += "Hoy puedes gastar ${money(d.limitCents)}."
            d.cardCents?.let { c ->
                val trips = c / 500
                lines += if (trips < 2) "Tarjeta MI: ${money(c.toLong())}, recárgala."
                else "Tarjeta MI: ${money(c.toLong())} ($trips viajes)."
            }
        } else {
            val day = buildList {
                d.steps?.takeIf { it > 0 }?.let { add(String.format(US, "%,d pasos", it)) }
                if (d.ridesToday > 0) add(String.format(US, "%.1f km en bici", d.bikeKmToday))
            }
            if (day.isNotEmpty()) lines += "Hoy: " + day.joinToString(" · ") + "."
            if (d.spendN > 0) lines += "Gastaste ${money(d.spendCents)} en ${d.spendN} ${if (d.spendN == 1) "movimiento" else "movimientos"}" +
                (if (d.limitCents > 0) (if (d.spendCents <= d.limitCents) ", dentro de tu límite." else ", ${money(d.spendCents - d.limitCents)} arriba de tu límite.") else ".")
            if (d.pendingN > 0) lines += "Tienes ${d.pendingN} ${if (d.pendingN == 1) "movimiento" else "movimientos"} del banco por revisar."
            weather(d, today = false)?.let { lines += it }
            agenda(d)?.let { lines += it }
            lines += pilas(d, onlyLow = true) ?: "Las pilas aguantan para mañana."
        }
        return (if (d.night) "Resumen del día" else "Buenos días") to lines
    }

    private fun weather(d: BriefData, today: Boolean): String? {
        if (d.max == null && d.nowTemp == null) return null
        val parts = mutableListOf<String>()
        if (today) {
            val now = listOfNotNull(d.nowTemp?.let { "$it°" }, sky(d.nowCode ?: d.code)).joinToString(" y ")
            if (now.isNotEmpty()) parts += now.replaceFirstChar { it.uppercase() } + " ahora."
        } else {
            parts += "Mañana" + (sky(d.code)?.let { " $it" } ?: "") + "."
        }
        if (d.max != null && d.min != null) parts += "Máx ${d.max}°, mín ${d.min}°."
        d.rain?.let { r ->
            when {
                r >= 40 -> parts += "Lluvia $r %: " + (if (today) "lleva paraguas." else "deja el paraguas a la mano.")
                r >= 20 -> parts += "Lluvia $r %."
            }
        }
        // The air only when it's worth knowing (bike!)
        d.aqi?.takeIf { it > 100 }?.let { parts += "Aire ${aqiLabel(it)} ($it): mejor sin bici." }
        if (today) d.uv?.let { u ->
            val v = Math.round(u).toInt()
            when {
                v >= 8 -> parts += "UV muy alto ($v): bloqueador."
                v >= 6 -> parts += "UV alto ($v): bloqueador."
            }
        }
        return parts.joinToString(" ")
    }

    private fun agenda(d: BriefData): String? {
        if (d.agenda.isEmpty()) return null
        val shown = d.agenda.take(3).joinToString(", ")
        val more = d.agenda.size - 3
        return (if (d.night) "Agenda de mañana: " else "Agenda: ") + shown + (if (more > 0) " y $more más" else "") + "."
    }

    /** Morning: all known batteries. Night: only the ones to charge (null = none). */
    private fun pilas(d: BriefData, onlyLow: Boolean): String? {
        val items = mutableListOf<String>()
        d.watchBat?.let { w ->
            if (!onlyLow || w <= 40) {
                val age = d.watchAgeMin ?: 0
                items += if (age > 90) "reloj ~$w % (hace ${age / 60} h)" else "reloj $w %"
            }
        }
        d.phoneBat?.let { p -> if (!onlyLow || (p <= 30 && !d.phoneCharging)) items += "cel $p %" + if (d.phoneCharging && !onlyLow) " cargando" else "" }
        d.bikePct?.let { b -> if (!onlyLow || b <= 30) items += "bici $b %" + (d.bikeKm?.let { " (~$it km)" } ?: "") }
        if (items.isEmpty()) return null
        return (if (onlyLow) "A cargar: " else "Pilas: ") + items.joinToString(", ") + "."
    }

    /** For the voice: no symbols the reader stumbles on. */
    fun spoken(title: String, lines: List<String>): String = (listOf(title) + lines).joinToString(". ")
        .replace(Regex("""\$([\d,]+)\.(\d{2})""")) { m ->
            val p = m.groupValues[1]; val c = m.groupValues[2]
            if (c == "00") "$p pesos" else "$p pesos con $c"
        }
        .replace(Regex("""(\d+) h (\d+) min""")) { "${it.groupValues[1]} horas ${it.groupValues[2]} minutos" }
        .replace(Regex("""hace (\d+) h\b"""), "hace $1 horas")
        .replace("Máx", "máxima").replace("mín", "mínima")
        .replace("°", " grados").replace(" %", " por ciento").replace("~", "unos ")
        .replace(" km", " kilómetros").replace(" · ", ", ").replace("UV", "u ve")
        .replace("..", ".")

    // ——— Spending from bank notices (only the day's total is kept, never the store or each amount) ———

    private fun plain(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")

    private val IN = listOf("deposit", "recibi", "abono", "reembolso", "devolucion", "te envi", "te transfiri", "te pago", "te pagaron", "ingreso")
    private val FAIL = listOf("rechazad", "declinad", "no se pudo", "no pudimos", "fallid", "cancelad")
    private val OUT = listOf("compra", "cargo", "pagaste", "pago con", "pago en", "pago de", "retiro", "retiraste", "transferiste",
        "enviaste", "domiciliac", "cobro", "con tu tarjeta", "gastaste")
    private val AMOUNT = Regex("""\$\s?([\d,]+)(?:\.(\d{1,2}))?""")

    /** Cents of money that LEFT (purchase, payment, withdrawal, transfer sent), or null. Call it only for real movements. */
    fun outCents(title: String, text: String): Long? {
        val all = "$title. $text"
        val p = plain(all)
        if (IN.any { it in p } || FAIL.any { it in p } || OUT.none { it in p }) return null
        if (com.jjas.tools.phone.money.Logic.CARD_PAY.any { it in p }) return null   // paying your card isn't spending
        return com.jjas.tools.phone.money.Logic.amount(all)
    }
}
