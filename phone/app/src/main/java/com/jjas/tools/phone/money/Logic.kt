package com.jjas.tools.phone.money

import java.text.Normalizer

/** A movement caught from a bank notice, waiting for you to confirm it at night. */
data class Pending(
    val id: Long, val bank: String, val pkg: String, val type: String, val amount: Long,
    val merchant: String, val text: String, val ts: Long,
    val account: String? = null, val category: String? = null,
)

/** Pure logic for the money section (tested on the computer). */
object Logic {
    private fun plain(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")

    private val IN = listOf("deposit", "recibi", "abono", "reembolso", "devolucion", "te envi", "te transfiri", "te pago", "te pagaron", "ingreso", "cashback")
    private val FAIL = listOf("rechazad", "declinad", "no se pudo", "no pudimos", "fallid", "cancelad")
    private val OUT = listOf("compra", "cargo", "pagaste", "pago con", "pago en", "pago de", "retiro", "retiraste", "transferiste",
        "enviaste", "domiciliac", "cobro", "con tu tarjeta", "gastaste")
    private val AMOUNT = Regex("""\$\s?([\d,]+)(?:\.(\d{1,2}))?""")

    /** («out»|«in», cents) of a bank notice already known to be a movement, or null. «Recibimos tu pago» (card payment) is not money in. */
    fun bankMovement(title: String, text: String): Pair<String, Long>? {
        val all = "$title. $text"
        val p = plain(all)
        if (FAIL.any { it in p }) return null
        if ("recibimos tu pago" in p || "pago a tu tarjeta" in p) return null   // moving money to the card, not spending or income
        val type = when {
            IN.any { it in p } -> "in"
            OUT.any { it in p } -> "out"
            else -> return null
        }
        val m = AMOUNT.find(all) ?: return null
        val pesos = m.groupValues[1].replace(",", "").toLongOrNull() ?: return null
        val cents = m.groupValues[2].padEnd(2, '0').ifEmpty { "00" }.toLong()
        return type to (pesos * 100 + cents).takeIf { it in 1..100_000_000 }.let { it ?: return null }
    }

    /** «Compraste $350 en OXXO SUC 123 con tu tarjeta» → «OXXO SUC 123». Empty when it can't tell. */
    fun merchant(title: String, text: String): String {
        val all = "$title. $text".replace(Regex("""[\p{So}\p{Cf}\uFE0F]"""), "")
        val m = Regex("""(?i)\b(?:en|a|de)\s+([A-ZÁÉÍÓÚÑ0-9][\wÁÉÍÓÚÑáéíóúñ&*.'\- ]{1,40}?)(?=\s+(?:con|por|el|la|desde|usando|tu|terminaci|\*|\d{1,2}/)|[.,;!]|$)""")
        for (r in m.findAll(all)) {
            val s = r.groupValues[1].trim().trimEnd('.', '-', '*')
            val pl = plain(s)
            if (s.length < 2 || pl.startsWith("tu ") || pl.startsWith("su ") || pl.contains("$") || pl in setOf("cuenta", "tarjeta", "linea", "mexico")) continue
            if (pl.first().isDigit() && pl.all { it.isDigit() || it == ' ' }) continue
            return s.take(30)
        }
        return ""
    }

    /** What the category rule is learned by: «OXXO SUC 123» → «oxxo suc». */
    fun merchantKey(s: String) = plain(s).replace(Regex("""\d+"""), "").replace(Regex("""[^a-z ]"""), " ").trim()
        .split(Regex("\\s+")).filter { it.length > 1 }.take(2).joinToString(" ")

    /** Guess which of your accounts a bank is (by name), when nothing was learned yet. */
    fun guessAccount(bank: String, accounts: List<Account>): String? {
        val b = plain(bank)
        return accounts.filter { !it.archived }.firstOrNull { plain(it.name).contains(b) || b.contains(plain(it.name)) }?.id
    }

    // ——— Charts ———

    data class Month(val ym: String, val income: Long, val spending: Long) { val saved get() = income - spending }

    /** Last [n] months (oldest first) of income and spending; transfers don't count. */
    fun months(txs: List<Tx>, lastYm: String, n: Int): List<Month> {
        val yms = generateSequence(lastYm) { prevYm(it) }.take(n).toList().reversed()
        val by = txs.filter { it.type != "move" }.groupBy { it.date.take(7) }
        return yms.map { ym ->
            val l = by[ym].orEmpty()
            Month(ym, l.filter { it.type == "in" }.sumOf { it.amount }, l.filter { it.type == "out" }.sumOf { it.amount })
        }
    }

    fun prevYm(ym: String): String {
        val y = ym.take(4).toInt(); val m = ym.substring(5, 7).toInt()
        return if (m == 1) "%04d-12".format(y - 1) else "%04d-%02d".format(y, m - 1)
    }

    /** Balance of [accountIds] at the end of each month (oldest first). */
    fun balanceByMonth(accounts: List<Account>, txs: List<Tx>, accountIds: Set<String>, lastYm: String, n: Int): List<Pair<String, Long>> {
        val yms = generateSequence(lastYm) { prevYm(it) }.take(n).toList().reversed()
        val sel = accounts.filter { it.id in accountIds }
        return yms.map { ym ->
            val upTo = txs.filter { it.date.take(7) <= ym }
            ym to balances(sel, upTo).filterKeys { it in accountIds }.values.sum()
        }
    }

    /** Spending of a month by category, biggest first, the rest together as «Otros». */
    fun byCategory(txs: List<Tx>, ym: String, top: Int = 5): List<Pair<String?, Long>> {
        val l = txs.filter { it.type == "out" && it.date.startsWith(ym) }.groupBy { it.category }
            .map { (k, v) -> k to v.sumOf { it.amount } }.sortedByDescending { it.second }
        if (l.size <= top) return l
        return l.take(top) + (OTHERS to l.drop(top).sumOf { it.second })
    }

    const val OTHERS = "__otros__"
}
