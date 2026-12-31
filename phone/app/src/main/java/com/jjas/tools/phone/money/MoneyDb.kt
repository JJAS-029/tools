package com.jjas.tools.phone.money

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** Al Día's money database (aldia.db, private to the app, no cloud). */
class MoneyDb private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "aldia.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""create table account (id text primary key, name text not null, icon text, color integer, kind text,
            opening integer not null default 0, in_total integer not null default 1, archived integer not null default 0, position integer)""")
        db.execSQL("""create table category (id text primary key, name text not null, type text not null, icon text, color integer,
            limit_cents integer not null default 0, position integer, archived integer not null default 0)""")
        db.execSQL("""create table tx (id text primary key, type text not null, amount integer not null, account text not null,
            to_account text, amount_to integer, category text, date text not null, time text, note text, source text)""")
        db.execSQL("create index tx_date on tx(date)")
        v2(db)
    }

    /** v2: movements caught from bank notices (until you confirm them) and what was learned (store → category, bank → account). */
    private fun v2(db: SQLiteDatabase) {
        db.execSQL("""create table pending (id integer primary key autoincrement, bank text, pkg text, type text, amount integer,
            merchant text, text text, ts integer)""")
        db.execSQL("create table rule (key text primary key, value text)")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        if (old < 2) {
            v2(db)
            db.execSQL("update account set kind = 'savings' where icon in ('🐷', '📈', '🏛️', '🔒')")
        }
    }

    // ——— Bank notices waiting for the night review ———

    fun addPending(p: Pending) = writableDatabase.insert("pending", null, ContentValues().apply {
        put("bank", p.bank); put("pkg", p.pkg); put("type", p.type); put("amount", p.amount); put("merchant", p.merchant)
        put("text", Logic.mask(p.text).take(200)); put("ts", p.ts)
    })

    /** Waiting more than 2 weeks: nobody is going to review it (audit 2026-12-30). */
    fun purgePending(now: Long) { writableDatabase.delete("pending", "ts < ?", arrayOf((now - 14 * 86_400_000L).toString())) }

    fun pending(): List<Pending> = readableDatabase.rawQuery("select * from pending order by ts", null).use { c ->
        c.all { Pending(l("id"), s("bank"), s("pkg"), s("type"), l("amount"), s("merchant"), s("text"), l("ts")) }
    }

    fun pendingCount(): Int = readableDatabase.rawQuery("select count(*) from pending", null).use { it.moveToFirst(); it.getInt(0) }

    /** Same movement already waiting (banks post twice)? */
    fun hasPending(pkg: String, type: String, amount: Long, since: Long): Boolean =
        readableDatabase.rawQuery("select 1 from pending where pkg = ? and type = ? and amount = ? and ts >= ? limit 1",
            arrayOf(pkg, type, amount.toString(), since.toString())).use { it.moveToFirst() }

    fun dropPending(id: Long) { writableDatabase.delete("pending", "id = ?", arrayOf(id.toString())) }

    fun rule(key: String): String? = readableDatabase.rawQuery("select value from rule where key = ?", arrayOf(key)).use { if (it.moveToFirst()) it.getString(0) else null }

    fun setRule(key: String, value: String?) {
        if (value == null) writableDatabase.delete("rule", "key = ?", arrayOf(key))
        else writableDatabase.insertWithOnConflict("rule", null, ContentValues().apply { put("key", key); put("value", value) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun accounts(): List<Account> = readableDatabase.rawQuery("select * from account order by archived, position, name", null).use { c ->
        c.all { Account(s("id"), s("name"), s("icon"), l("color"), s("kind"), l("opening"), l("in_total") == 1L, l("archived") == 1L, l("position").toInt()) }
    }

    fun categories(): List<Category> = readableDatabase.rawQuery("select * from category order by archived, type, position, name", null).use { c ->
        c.all { Category(s("id"), s("name"), s("type"), s("icon"), l("color"), l("limit_cents"), l("position").toInt(), l("archived") == 1L) }
    }

    /** Movements, newest first ([from], [to] = yyyy-MM-dd, inclusive). */
    fun txs(from: String = "0000", to: String = "9999"): List<Tx> =
        readableDatabase.rawQuery("select * from tx where date >= ? and date <= ? order by date desc, time desc, rowid desc", arrayOf(from, to)).use { c ->
            c.all {
                Tx(s("id"), s("type"), l("amount"), s("account"), sn("to_account"), ln("amount_to"), sn("category"), s("date"),
                    sn("time"), s("note"), s("source"))
            }
        }

    fun count(): Int = readableDatabase.rawQuery("select count(*) from tx", null).use { it.moveToFirst(); it.getInt(0) }

    /**
     * Replaces the movements that came from an earlier import with this one; what you added here stays.
     * Accounts and categories you already had keep what you changed (kind, total, archived, name, limit…): only the opening comes again.
     */
    fun replaceImport(d: Imported) {
        val db = writableDatabase
        val haveAcc = accounts().associateBy { it.id }
        val haveCat = categories().map { it.id }.toSet()
        db.beginTransaction()
        try {
            db.delete("tx", "source = 'import'", null)
            for (a in d.accounts) haveAcc[a.id]?.let { old ->
                db.update("account", ContentValues().apply { put("opening", a.opening) }, "id = ?", arrayOf(old.id))
            } ?: db.insertWithOnConflict("account", null, ContentValues().apply {
                put("id", a.id); put("name", a.name); put("icon", a.icon); put("color", a.color); put("kind", a.kind)
                put("opening", a.opening); put("in_total", if (a.inTotal) 1 else 0); put("archived", if (a.archived) 1 else 0); put("position", a.position)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            for (k in d.categories) if (k.id !in haveCat) db.insertWithOnConflict("category", null, ContentValues().apply {
                put("id", k.id); put("name", k.name); put("type", k.type); put("icon", k.icon); put("color", k.color)
                put("limit_cents", k.limit); put("position", k.position); put("archived", if (k.archived) 1 else 0)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            for (t in d.txs) insert(db, t)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun add(t: Tx) = insert(writableDatabase, t)   // same id → replaces (that's how a movement is edited)

    fun deleteTx(id: String) = writableDatabase.delete("tx", "id = ?", arrayOf(id))

    fun saveAccount(a: Account) = writableDatabase.insertWithOnConflict("account", null, ContentValues().apply {
        put("id", a.id); put("name", a.name); put("icon", a.icon); put("color", a.color); put("kind", a.kind)
        put("opening", a.opening); put("in_total", if (a.inTotal) 1 else 0); put("archived", if (a.archived) 1 else 0); put("position", a.position)
    }, SQLiteDatabase.CONFLICT_REPLACE)

    fun saveCategory(k: Category) = writableDatabase.insertWithOnConflict("category", null, ContentValues().apply {
        put("id", k.id); put("name", k.name); put("type", k.type); put("icon", k.icon); put("color", k.color)
        put("limit_cents", k.limit); put("position", k.position); put("archived", if (k.archived) 1 else 0)
    }, SQLiteDatabase.CONFLICT_REPLACE)

    private fun insert(db: SQLiteDatabase, t: Tx) = db.insertWithOnConflict("tx", null, ContentValues().apply {
        put("id", t.id); put("type", t.type); put("amount", t.amount); put("account", t.account); put("to_account", t.toAccount)
        put("amount_to", t.amountTo); put("category", t.category); put("date", t.date); put("time", t.time); put("note", t.note); put("source", t.source)
    }, SQLiteDatabase.CONFLICT_REPLACE)

    private class Row(val c: Cursor) {
        fun s(k: String) = c.getString(c.getColumnIndexOrThrow(k)) ?: ""
        fun sn(k: String): String? = c.getColumnIndexOrThrow(k).let { if (c.isNull(it)) null else c.getString(it) }
        fun l(k: String) = c.getLong(c.getColumnIndexOrThrow(k))
        fun ln(k: String): Long? = c.getColumnIndexOrThrow(k).let { if (c.isNull(it)) null else c.getLong(it) }
    }

    private fun <T> Cursor.all(f: Row.() -> T): List<T> { val r = Row(this); val out = ArrayList<T>(count); while (moveToNext()) out += r.f(); return out }

    companion object {
        @Volatile private var one: MoneyDb? = null
        fun get(ctx: Context) = one ?: synchronized(this) { one ?: MoneyDb(ctx.applicationContext).also { one = it } }

        /** Small summary for the screens; refreshed after each change. */
        data class Summary(val txs: Int = 0, val accounts: Int = 0, val total: Long = 0, val message: String = "")
        private val _summary = MutableStateFlow(Summary())
        val summary: StateFlow<Summary> = _summary

        /** A bank notice that is a movement: keep it for tonight's review (only here on the phone). */
        fun capture(ctx: Context, pkg: String, bank: String, title: String, text: String, now: Long) = runCatching {
            val (type, amount) = Logic.bankMovement(title, text) ?: return@runCatching
            val db = get(ctx)
            if (db.hasPending(pkg, type, amount, now - 10 * 60_000)) return@runCatching
            db.purgePending(now)
            db.addPending(Pending(0, bank, pkg, type, amount, Logic.merchant(title, text), "$title. $text", now))
        }.onFailure { android.util.Log.w("Money", "capture: ${it.message}") }

        /** Confirmed: becomes a movement, and the store → category and bank → account are learned. */
        fun confirm(ctx: Context, p: Pending, account: String, category: String?, type: String) {
            val db = get(ctx)
            val t = java.time.Instant.ofEpochMilli(p.ts).atZone(java.time.ZoneId.systemDefault())
            db.add(Tx(java.util.UUID.randomUUID().toString(), type, p.amount, account, category = category, date = t.toLocalDate().toString(),
                time = "%02d:%02d".format(t.hour, t.minute), note = p.merchant.ifEmpty { p.bank }, source = "bank"))
            db.setRule("acc:" + p.pkg, account)
            Logic.merchantKey(p.merchant).takeIf { it.isNotEmpty() && category != null }?.let { db.setRule("cat:$it", category) }
            db.dropPending(p.id)
        }

        /** What the review screen proposes for a waiting movement. */
        fun suggest(ctx: Context, p: Pending, accounts: List<Account>): Pending {
            val db = get(ctx)
            val acc = db.rule("acc:" + p.pkg)?.takeIf { id -> accounts.any { it.id == id && !it.archived } } ?: Logic.guessAccount(p.bank, accounts)
            val cat = Logic.merchantKey(p.merchant).takeIf { it.isNotEmpty() }?.let { db.rule("cat:$it") }
            return p.copy(account = acc, category = cat)
        }

        fun refresh(ctx: Context, message: String = _summary.value.message) {
            val db = get(ctx)
            val acc = db.accounts()
            val bal = balances(acc, db.txs())
            _summary.value = Summary(db.count(), acc.count { !it.archived }, acc.filter { it.inTotal && !it.archived }.sumOf { bal[it.id] ?: 0 }, message)
        }

        /** «Gestor de gastos» backup chosen by you → this database. The copy of its file is deleted at the end. */
        suspend fun importBackup(ctx: Context, uri: Uri): String = withContext(Dispatchers.IO) {
            val dir = File(ctx.cacheDir, "import").apply { mkdirs() }
            try {
                val dbFile = ctx.contentResolver.openInputStream(uri)?.use { MyFinanceImport.extractDb(it, dir) } ?: error("No pude abrir el archivo")
                val src = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
                val data = src.use { MyFinanceImport.map(AndroidSource(it)) }
                get(ctx).replaceImport(data)
                val msg = "Listo: ${data.txs.size} movimientos, ${data.accounts.size} cuentas y ${data.categories.size} categorías" +
                    if (data.skipped > 0) " (${data.skipped} sin cuenta se saltaron)" else ""
                refresh(ctx, msg); msg
            } catch (e: Exception) {
                val msg = "No se pudo importar: ${e.message}"; refresh(ctx, msg); msg
            } finally { dir.deleteRecursively() }
        }
    }

    private class AndroidSource(val db: SQLiteDatabase) : MyFinanceImport.MfSource {
        private fun <T> q(sql: String, f: (Cursor) -> T): List<T> = db.rawQuery(sql, null).use { c -> buildList { while (c.moveToNext()) add(f(c)) } }
        private fun Cursor.sn(i: Int): String? = if (isNull(i)) null else getString(i)
        private fun Cursor.b(i: Int) = !isNull(i) && getLong(i) != 0L
        override fun accounts() = q(MyFinanceImport.Q_ACCOUNTS) {
            MyFinanceImport.MfAccount(it.getString(0), it.sn(1).orEmpty(), it.sn(2), it.getLong(3), it.b(4), it.b(5), it.b(6), it.getInt(7),
                if (it.isNull(8)) null else it.getLong(8))
        }
        override fun categories() = q(MyFinanceImport.Q_CATEGORIES) {
            MyFinanceImport.MfCategory(it.getString(0), it.sn(1).orEmpty(), it.sn(2).orEmpty(), it.sn(3), it.getLong(4), it.getLong(5), it.getInt(6), it.b(7), it.b(8))
        }
        override fun transactions() = q(MyFinanceImport.Q_TX) {
            MyFinanceImport.MfTx(it.getString(0), it.sn(1).orEmpty(), it.getLong(2), it.sn(3).orEmpty(), it.sn(4), it.b(5), it.sn(6), it.sn(7))
        }
        override fun transfers() = q(MyFinanceImport.Q_TRANSFERS) {
            MyFinanceImport.MfTransfer(it.getString(0), it.getLong(1), it.getLong(2), it.sn(3).orEmpty(), it.sn(4), it.b(5), it.sn(6), it.sn(7))
        }
    }
}
