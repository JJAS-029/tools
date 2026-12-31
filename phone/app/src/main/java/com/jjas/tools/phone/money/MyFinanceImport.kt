package com.jjas.tools.phone.money

import java.io.File
import java.io.InputStream

/**
 * Imports a «Gestor de gastos» (My Finance, ru.innim.my_finance) backup: a .mmbackup file is a
 * zip (with a few bytes before it) holding its SQLite database MyFinance.db. Here only the
 * mapping, pure, so it's tested on the computer; reading the database is done by [MfSource].
 */
object MyFinanceImport {

    data class MfAccount(val uid: String, val title: String, val icon: String?, val color: Long, val ignoreInBalance: Boolean,
                         val archived: Boolean, val removed: Boolean, val position: Int, val balance: Long?)
    data class MfCategory(val uid: String, val title: String, val type: String, val icon: String?, val color: Long,
                          val limit: Long, val position: Int, val archived: Boolean, val removed: Boolean)
    data class MfTx(val uid: String, val type: String, val amount: Long, val date: String, val comment: String?,
                    val removed: Boolean, val account: String?, val category: String?)
    data class MfTransfer(val uid: String, val from: Long, val to: Long, val date: String, val comment: String?,
                          val removed: Boolean, val fromAccount: String?, val toAccount: String?)

    /** What the backup's database gives (SQLite on the phone, JDBC in tests). */
    interface MfSource {
        fun accounts(): List<MfAccount>
        fun categories(): List<MfCategory>
        fun transactions(): List<MfTx>
        fun transfers(): List<MfTransfer>
    }

    /** The queries, the same for both readers. Links (account, category) live in sync_link. */
    const val Q_ACCOUNTS = """select a.uid, a.title, a.icon, a.color, a.ignoreInBalance, (a.isArchived = 1 or a.isActive = 0), a.isRemoved,
        a.position, ab.value from account a left join account_balance ab on ab.uid = a.uid"""
    const val Q_CATEGORIES = """select uid, title, type, icon, color, coalesce(limitAmount, 0), position, isArchived, isRemoved from category"""
    const val Q_TX = """select t.uid, t.type, t.amountInAccountCurrency, t.date, t.comment, t.isRemoved,
        (select otherUid from sync_link where entityType = 'Transaction' and entityUid = t.uid and otherType = 'Account' and isRemoved = 0 limit 1),
        (select otherUid from sync_link where entityType = 'Transaction' and entityUid = t.uid and otherType = 'Category' and isRemoved = 0 limit 1)
        from "transaction" t"""
    const val Q_TRANSFERS = """select r.uid, r.fromAmount, r.toAmount, r.date, r.comment, r.isRemoved,
        (select otherUid from sync_link where entityType = 'Transfer' and entityUid = r.uid and otherType = 'FromAccount' and isRemoved = 0 limit 1),
        (select otherUid from sync_link where entityType = 'Transfer' and entityUid = r.uid and otherType = 'ToAccount' and isRemoved = 0 limit 1)
        from transfer r"""

    /** Copies the zip out of the .mmbackup (skipping the bytes before «PK») and takes MyFinance.db. */
    fun extractDb(input: InputStream, dir: File): File {
        val bytes = input.readBytes()
        val start = (0 until bytes.size - 3).firstOrNull {
            bytes[it] == 0x50.toByte() && bytes[it + 1] == 0x4B.toByte() && bytes[it + 2] == 3.toByte() && bytes[it + 3] == 4.toByte()
        } ?: error("No parece un respaldo de Gestor de gastos")
        val zip = File(dir, "respaldo.zip").apply { writeBytes(bytes.copyOfRange(start, bytes.size)) }
        val out = File(dir, "MyFinance.db")
        try {
            java.util.zip.ZipFile(zip).use { z ->
                val e = z.getEntry("MyFinance.db") ?: error("El respaldo no trae la base de datos")
                z.getInputStream(e).use { s -> out.outputStream().use { s.copyTo(it) } }
            }
        } finally { zip.delete() }
        return out
    }

    fun map(src: MfSource): Imported {
        val cats = src.categories().filter { !it.removed }.map {
            Category(it.uid, it.title.trim(), if (it.type == "Income") "in" else "out", categoryIcon(it.icon), it.color,
                it.limit.coerceAtLeast(0), it.position, it.archived)
        }
        val catIds = cats.map { it.id }.toSet()
        val rawAcc = src.accounts().filter { !it.removed }
        val accIds = rawAcc.map { it.uid }.toSet()
        var skipped = 0
        val txs = mutableListOf<Tx>()
        for (t in src.transactions()) {
            if (t.removed) continue
            val acc = t.account?.takeIf { it in accIds }
            val type = when (t.type) { "Income" -> "in"; "Expense" -> "out"; else -> null }
            if (acc == null || type == null || t.amount <= 0) { skipped++; continue }
            txs += Tx("mf-" + t.uid, type, t.amount, acc, category = t.category?.takeIf { it in catIds },
                date = t.date.take(10), note = t.comment?.trim().orEmpty(), source = "import")
        }
        for (r in src.transfers()) {
            if (r.removed) continue
            val from = r.fromAccount?.takeIf { it in accIds }; val to = r.toAccount?.takeIf { it in accIds }
            if (from == null || to == null || r.from <= 0) { skipped++; continue }
            txs += Tx("mf-" + r.uid, "move", r.from, from, toAccount = to, amountTo = r.to.takeIf { it > 0 && it != r.from },
                date = r.date.take(10), note = r.comment?.trim().orEmpty(), source = "import")
        }
        // The backup keeps each account's balance as it is now: the opening is what makes the movements add up to it.
        // No saved balance = Gestor shows it as $0 (accounts it zeroed), not the sum of their old movements
        val zero = rawAcc.map { a -> Account(a.uid, a.title.trim(), accountIcon(a.icon), a.color, kindOf(a.icon), 0, !a.ignoreInBalance, a.archived, a.position) }
        val sums = balances(zero, txs)
        val accounts = zero.zip(rawAcc).map { (a, raw) -> a.copy(opening = (raw.balance ?: 0) - (sums[a.id] ?: 0)) }
        return Imported(accounts, cats, txs.sortedWith(compareBy({ it.date }, { it.id })), skipped)
    }

    private fun kindOf(icon: String?) = when (icon) {
        "credit_card" -> "credit"
        "cash", "purse" -> "cash"
        "piggy_bank", "investments", "deposit", "safe" -> "savings"
        else -> "debit"
    }

    private val CAT_ICONS = mapOf(
        "bank" to "🏦", "bicycle" to "🚲", "burger" to "🍔", "cafe" to "☕", "candle" to "🕯️", "car" to "🚗", "chandelier" to "🛋️",
        "children" to "🧸", "city" to "🏙️", "cleaning_alt" to "🧽", "clothes" to "👕", "delivery" to "🛵", "education" to "🎓",
        "family" to "👨‍👩‍👧", "flowers" to "💐", "fruits" to "🍎", "gps" to "📍", "heart" to "❤️", "home" to "🏠", "investing" to "📈",
        "love" to "💕", "mobile" to "📱", "movie" to "🎬", "music" to "🎵", "other" to "⋯", "parcel" to "📦", "pets" to "🐾",
        "prepaid" to "💳", "present" to "🎁", "products" to "🛒", "purse" to "👛", "repairs" to "🔧", "return" to "↩️",
        "sneakers" to "👟", "sport" to "🏋️", "taxi" to "🚕", "transport" to "🚇", "travels" to "✈️", "web" to "🌐",
    )
    private val ACC_ICONS = mapOf(
        "bank" to "🏦", "cards" to "💳", "cash" to "💵", "credit_card" to "💳", "deposit" to "🏛️", "investments" to "📈",
        "online_wallet" to "📲", "parachute" to "🪂", "paypal" to "🅿️", "piggy_bank" to "🐷", "purse" to "👛", "safe" to "🔒",
        "british_pound" to "💷", "binance_usd" to "🪙", "dogecoin" to "🪙", "litecoin" to "🪙", "ton" to "🪙", "tron" to "🪙",
        "usd_coin" to "🪙", "zcash" to "🪙",
    )

    fun categoryIcon(name: String?) = CAT_ICONS[name] ?: "💰"
    fun accountIcon(name: String?) = ACC_ICONS[name] ?: "💰"
}
