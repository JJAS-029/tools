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
class MoneyDb private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "aldia.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""create table account (id text primary key, name text not null, icon text, color integer, kind text,
            opening integer not null default 0, in_total integer not null default 1, archived integer not null default 0, position integer)""")
        db.execSQL("""create table category (id text primary key, name text not null, type text not null, icon text, color integer,
            limit_cents integer not null default 0, position integer, archived integer not null default 0)""")
        db.execSQL("""create table tx (id text primary key, type text not null, amount integer not null, account text not null,
            to_account text, amount_to integer, category text, date text not null, time text, note text, source text)""")
        db.execSQL("create index tx_date on tx(date)")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {}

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

    /** Replaces everything that came from an earlier import with this one; what you added here stays. */
    fun replaceImport(d: Imported) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("tx", "source = 'import'", null)
            for (a in d.accounts) db.insertWithOnConflict("account", null, ContentValues().apply {
                put("id", a.id); put("name", a.name); put("icon", a.icon); put("color", a.color); put("kind", a.kind)
                put("opening", a.opening); put("in_total", if (a.inTotal) 1 else 0); put("archived", if (a.archived) 1 else 0); put("position", a.position)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            for (k in d.categories) db.insertWithOnConflict("category", null, ContentValues().apply {
                put("id", k.id); put("name", k.name); put("type", k.type); put("icon", k.icon); put("color", k.color)
                put("limit_cents", k.limit); put("position", k.position); put("archived", if (k.archived) 1 else 0)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            for (t in d.txs) insert(db, t)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun add(t: Tx) = insert(writableDatabase, t)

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
