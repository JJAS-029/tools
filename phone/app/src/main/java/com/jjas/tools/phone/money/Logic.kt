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
        if (CARD_PAY.any { it in p }) return null   // moving money to the card, not spending or income
        val type = when {
            IN.any { it in p } -> "in"
            OUT.any { it in p } -> "out"
            else -> return null
        }
        return type to (amount(all) ?: return null)
    }

    /** Paying your own card: not spending, not income. */
    val CARD_PAY = listOf("recibimos tu pago", "pago a tu tarjeta", "pago de tu tarjeta", "pago a tu credito", "pago de tu credito", "abono a tu tarjeta")

    /** The movement's amount: the first «$» that isn't the balance or the limit («Saldo disponible $15,000 tras compra de $120» → 120). */
    fun amount(all: String): Long? {
        val found = AMOUNT.findAll(all).toList()
        val m = found.firstOrNull { r -> val before = plain(all.substring(maxOf(0, r.range.first - 25), r.range.first)); SKIP_AMOUNT.none { it in before } }
            ?: found.firstOrNull() ?: return null
        val pesos = m.groupValues[1].replace(",", "").toLongOrNull() ?: return null
        val cents = m.groupValues[2].padEnd(2, '0').ifEmpty { "00" }.toLong()
        return (pesos * 100 + cents).takeIf { it in 1..100_000_000 }
    }
    private val SKIP_AMOUNT = listOf("saldo", "disponible", "limite", "credito de")

    /** «Compraste $350 en OXXO SUC 123 con tu tarjeta» → «OXXO SUC 123». Empty when it can't tell. */
    fun merchant(title: String, text: String): String {
        val all = "$title. $text".replace(Regex("""[\p{So}\p{Cf}\uFE0F]"""), "")
        fun re(words: String) = Regex("""(?i)\b(?:$words)\s+([A-ZÁÉÍÓÚÑ0-9][\wÁÉÍÓÚÑáéíóúñ&*.'\- ]{1,40}?)(?=\s+(?:con|por|el|la|desde|usando|tu|terminaci|\*|\d{1,2}/)|[.,;!]|$)""")
        // «en OXXO» says the store better than «de servicios» or «a 6 meses»: «en» first
        for (r in re("en").findAll(all) + re("a|de").findAll(all)) {
            val s = r.groupValues[1].trim().trimEnd('.', '-', '*')
            val pl = plain(s)
            if (s.length < 2 || pl.startsWith("tu ") || pl.startsWith("su ") || pl.contains("$") || pl in GENERIC || pl.split(' ').first() in GENERIC) continue
            if (pl.first().isDigit() && pl.all { it.isDigit() || it == ' ' }) continue
            return s.take(30)
        }
        return ""
    }

    private val GENERIC = setOf("cuenta", "tarjeta", "linea", "mexico", "efectivo", "servicios", "servicio", "terceros", "credito", "debito",
        "meses", "compra", "compras", "pago", "retiro", "transferencia", "nomina")

    /** Card / account digits out of a notice before keeping it: «**1234», «terminación 1234», long numbers. */
    fun mask(s: String) = s
        .replace(Regex("""(?i)(terminaci[oó]n|termina en|con terminaci[oó]n|cuenta|tarjeta)\s*(\*+\s*)?\d{3,}"""), "$1 ****")
        .replace(Regex("""[*•·]+\s?\d{3,4}"""), "****")
        .replace(Regex("""\b\d{8,}\b"""), "****")

    /** What the category rule is learned by: «OXXO SUC 123» → «oxxo suc». */
    fun merchantKey(s: String) = plain(s).replace(Regex("""\d+"""), "").replace(Regex("""[^a-z ]"""), " ").trim()
        .split(Regex("\\s+")).filter { it.length > 1 }.take(2).joinToString(" ")

    /** Guess which of your accounts a bank is (by name), when nothing was learned yet. */
    fun guessAccount(bank: String, accounts: List<Account>): String? {
        val b = plain(bank)
        if (b.isBlank()) return null
        return accounts.filter { !it.archived && it.name.isNotBlank() }.firstOrNull { plain(it.name).contains(b) || b.contains(plain(it.name)) }?.id
    }

    /**
     * Spending between two dates (inclusive), counting what you saved in Dinero and the bank notices still waiting
     * for the night review (so «Hoy» and Dinero say the same). → (cents, how many) for [day] and for the whole range.
     */
    fun spent(txs: List<Tx>, pending: List<Pending>, from: String, day: String, zone: java.time.ZoneId): Triple<Long, Int, Long> {
        val outs = txs.filter { it.type == "out" && it.date >= from && it.date <= day }
        val waiting = pending.filter { it.type == "out" }.map { java.time.Instant.ofEpochMilli(it.ts).atZone(zone).toLocalDate().toString() to it.amount }
            .filter { (d, _) -> d >= from && d <= day }
        val today = outs.filter { it.date == day }
        val waitToday = waiting.filter { it.first == day }
        return Triple(today.sumOf { it.amount } + waitToday.sumOf { it.second }, today.size + waitToday.size,
            outs.sumOf { it.amount } + waiting.sumOf { it.second })
    }

    /** Search in movements: every word must be in the note, category, account(s), the date or the amount («350», «350.50»). */
    fun matches(t: Tx, query: String, category: String?, account: String?, toAccount: String?): Boolean {
        val pesos = t.amount / 100; val cents = t.amount % 100
        val hay = plain(listOfNotNull(t.note, category, account, toAccount, t.date, "$pesos", "%d.%02d".format(pesos, cents),
            when (t.type) { "out" -> "gasto"; "in" -> "ingreso"; else -> "transferencia" }).joinToString(" "))
        return plain(query).replace(",", "").split(Regex("\\s+")).filter { it.isNotBlank() }.all { it in hay }
    }

    // ——— Charts ———

    /**
     * Counts as income or spending of the month: has a category. Without one they're usually balance adjustments
     * (Gestor de gastos: moving savings around shows up as huge «gastos» with no category); transfers never count.
     */
    fun counts(t: Tx) = t.type != "move" && t.category != null

    data class Month(val ym: String, val income: Long, val spending: Long) { val saved get() = income - spending }

    /** Last [n] months (oldest first) of income and spending; transfers don't count. */
    fun months(txs: List<Tx>, lastYm: String, n: Int): List<Month> {
        val yms = generateSequence(lastYm) { prevYm(it) }.take(n).toList().reversed()
        val by = txs.filter { counts(it) }.groupBy { it.date.take(7) }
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
        // One pass: what each month changed in these accounts, then add up month by month
        var total = accounts.filter { it.id in accountIds }.sumOf { it.opening }
        val change = HashMap<String, Long>()
        val first = yms.first()
        for (t in txs) {
            val d = when (t.type) {
                "in" -> if (t.account in accountIds) t.amount else 0
                "out" -> if (t.account in accountIds) -t.amount else 0
                else -> (if (t.account in accountIds) -t.amount else 0) + (if (t.toAccount in accountIds) (t.amountTo ?: t.amount) else 0)
            }
            if (d == 0L) continue
            val ym = t.date.take(7)
            if (ym < first) total += d else change[ym] = (change[ym] ?: 0) + d
        }
        return yms.map { ym -> total += change[ym] ?: 0; ym to total }
    }

    /** Spending of a month by category, biggest first, the rest together as «Otros». */
    fun byCategory(txs: List<Tx>, ym: String, top: Int = 5): List<Pair<String?, Long>> {
        val l = txs.filter { it.type == "out" && counts(it) && it.date.startsWith(ym) }.groupBy { it.category }
            .map { (k, v) -> k to v.sumOf { it.amount } }.sortedByDescending { it.second }
        if (l.size <= top) return l
        return l.take(top) + (OTHERS to l.drop(top).sumOf { it.second })
    }

    const val OTHERS = "__otros__"
}
