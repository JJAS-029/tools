package com.jjas.tools.phone.money

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * «Gastos hoy» on the watch (through the local server, /gasto): how much you can still spend today and
 * a quick way to write down a spending. Only names go to the watch (no balances, no bank data).
 */
object WatchSpend {
    /** GET: {ok, limit, spent, count, pending, cats:[{id,n}], accs:[{id,n}]} (cents; most used first). */
    fun state(ctx: Context): String {
        val db = MoneyDb.get(ctx)
        val today = LocalDate.now().toString()
        val pending = db.pending()
        val (spent, count, _) = Logic.spent(db.txs(from = today, to = today), pending, today, today, ZoneId.systemDefault())
        val recent = db.txs(from = LocalDate.now().minusDays(60).toString())
        val catUse = recent.mapNotNull { it.category }.groupingBy { it }.eachCount()
        val accUse = recent.filter { it.type == "out" }.groupingBy { it.account }.eachCount()
        val all = db.categories().filter { !it.archived }
        val cats = all.filter { it.type == "out" }.sortedByDescending { catUse[it.id] ?: 0 }.take(10)
        val icats = all.filter { it.type == "in" }.sortedByDescending { catUse[it.id] ?: 0 }.take(6)
        val accs = db.accounts().filter { !it.archived }.sortedByDescending { accUse[it.id] ?: 0 }.take(6)
        val limit = ctx.getSharedPreferences("brief", Context.MODE_PRIVATE).getLong("limitCents", 0)
        return JSONObject().put("ok", true).put("limit", limit).put("spent", spent).put("count", count).put("pending", pending.size)
            .put("cats", JSONArray(cats.map { JSONObject().put("id", it.id).put("n", it.name) }))
            .put("icats", JSONArray(icats.map { JSONObject().put("id", it.id).put("n", it.name) }))
            .put("accs", JSONArray(accs.map { JSONObject().put("id", it.id).put("n", it.name) }))
            .toString()
    }

    /** POST {id, type: out|in, amount, cat, acc}: a spending (or cash coming in) of today, now. The watch's id makes a repeated send replace, not duplicate. */
    fun add(ctx: Context, body: String): String {
        val o = runCatching { JSONObject(body) }.getOrNull() ?: return """{"ok":false}"""
        val db = MoneyDb.get(ctx)
        val type = if (o.optString("type") == "in") "in" else "out"
        val amount = o.optLong("amount")
        val acc = o.optString("acc").takeIf { id -> db.accounts().any { it.id == id && !it.archived } }
        val cat = o.optString("cat").takeIf { id -> db.categories().any { it.id == id && it.type == type } }
        val id = o.optString("id").filter { it.isLetterOrDigit() || it == '-' }.take(40)
        if (amount !in 1..100_000_000L || acc == null || id.length < 6) return """{"ok":false,"error":"datos"}"""
        val now = LocalTime.now()
        db.add(Tx("reloj-$id", type, amount, acc, category = cat, date = LocalDate.now().toString(),
            time = "%02d:%02d".format(java.util.Locale.US, now.hour, now.minute), note = "", source = "reloj"))
        com.jjas.tools.phone.brief.Brief.invalidate()
        com.jjas.tools.phone.brief.HoyWidget.update(ctx)
        return state(ctx)
    }
}
