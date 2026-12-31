package com.jjas.tools.phone.money

/**
 * Al Día's money: accounts, categories and movements. Amounts are always cents (Long), positive;
 * the type says the direction. Everything lives only on the phone (aldia.db).
 */
data class Account(
    val id: String, val name: String, val icon: String, val color: Long,
    /** debit | cash | credit */
    val kind: String,
    /** Balance before the first movement we know of (so balance = opening + movements). */
    val opening: Long,
    val inTotal: Boolean, val archived: Boolean, val position: Int,
)

data class Category(
    val id: String, val name: String,
    /** out | in */
    val type: String,
    val icon: String, val color: Long, val limit: Long, val position: Int, val archived: Boolean,
)

data class Tx(
    val id: String,
    /** out | in | move */
    val type: String,
    val amount: Long,
    val account: String,
    val toAccount: String? = null,
    /** Only for a transfer whose arriving amount differs (other currency). */
    val amountTo: Long? = null,
    val category: String? = null,
    /** yyyy-MM-dd */
    val date: String,
    /** HH:mm, when known */
    val time: String? = null,
    val note: String = "",
    /** import | manual | bank | watch */
    val source: String = "manual",
)

data class Imported(val accounts: List<Account>, val categories: List<Category>, val txs: List<Tx>, val skipped: Int)

/** Balance of each account: opening + income − spending ± transfers. Pure. */
fun balances(accounts: List<Account>, txs: List<Tx>): Map<String, Long> {
    val b = accounts.associate { it.id to it.opening }.toMutableMap()
    for (t in txs) when (t.type) {
        "out" -> b[t.account] = (b[t.account] ?: 0) - t.amount
        "in" -> b[t.account] = (b[t.account] ?: 0) + t.amount
        "move" -> {
            b[t.account] = (b[t.account] ?: 0) - t.amount
            t.toAccount?.let { b[it] = (b[it] ?: 0) + (t.amountTo ?: t.amount) }
        }
    }
    return b
}
