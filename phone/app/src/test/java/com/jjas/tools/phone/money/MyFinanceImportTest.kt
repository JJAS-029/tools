package com.jjas.tools.phone.money

import com.jjas.tools.phone.money.MyFinanceImport.MfAccount
import com.jjas.tools.phone.money.MyFinanceImport.MfCategory
import com.jjas.tools.phone.money.MyFinanceImport.MfTransfer
import com.jjas.tools.phone.money.MyFinanceImport.MfTx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.sql.DriverManager

class MyFinanceImportTest {
    private class Fake(val a: List<MfAccount>, val c: List<MfCategory>, val t: List<MfTx>, val r: List<MfTransfer>) : MyFinanceImport.MfSource {
        override fun accounts() = a; override fun categories() = c; override fun transactions() = t; override fun transfers() = r
    }

    @Test fun mapsAndKeepsTheBalances() {
        val src = Fake(
            listOf(MfAccount("nu", "Nu ", "cards", 1, false, false, false, 0, 50_000),
                MfAccount("cash", "Cartera", "purse", 2, false, false, false, 1, 10_000),
                MfAccount("old", "Vieja", "bank", 3, true, true, false, 2, null),
                MfAccount("gone", "Borrada", "bank", 3, false, false, true, 3, 999)),
            listOf(MfCategory("food", "Comida", "Expense", "burger", 9, 500_000, 0, false, false),
                MfCategory("pay", "Salario", "Income", "bank", 9, 0, 1, false, false),
                MfCategory("x", "Borrada", "Expense", "car", 9, 0, 2, false, true)),
            listOf(MfTx("1", "Expense", 8_750, "2026-12-30", " OXXO ", false, "nu", "food"),
                MfTx("2", "Income", 100_000, "2026-12-29", null, false, "nu", "pay"),
                MfTx("3", "Expense", 500, "2026-12-29", null, true, "nu", "food"),        // removed
                MfTx("4", "Expense", 700, "2026-12-29", null, false, "gone", "food"),     // account removed
                MfTx("5", "Expense", 1_000, "2026-12-28", null, false, "cash", "x")),     // category removed → none
            listOf(MfTransfer("t", 20_000, 20_000, "2026-12-29", null, false, "nu", "cash")),
        )
        val d = MyFinanceImport.map(src)
        assertEquals(listOf("nu", "cash", "old"), d.accounts.map { it.id })
        assertEquals("Nu", d.accounts[0].name)
        assertEquals("cash", d.accounts[1].kind)
        assertEquals(2, d.categories.size)
        assertEquals("🍔", d.categories[0].icon)
        assertEquals(1, d.skipped)
        assertEquals(4, d.txs.size) // 1, 2, 5 and the transfer
        assertEquals("OXXO", d.txs.first { it.id == "mf-1" }.note)
        assertEquals(null, d.txs.first { it.id == "mf-5" }.category)
        // The balances come out as the backup had them
        val b = balances(d.accounts, d.txs)
        assertEquals(50_000L, b["nu"]); assertEquals(10_000L, b["cash"]); assertEquals(0L, b["old"])
    }

    @Test fun extractsDbFromPrefixedZip() {
        val dir = createTempDir()
        val bos = java.io.ByteArrayOutputStream()
        bos.write(ByteArray(8) { 8 })
        java.util.zip.ZipOutputStream(bos).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry("MyFinance.db")); z.write("hola".toByteArray()); z.closeEntry()
            z.putNextEntry(java.util.zip.ZipEntry("backup_meta")); z.write("{}".toByteArray()); z.closeEntry()
        }
        val f = MyFinanceImport.extractDb(bos.toByteArray().inputStream(), dir)
        assertEquals("hola", f.readText())
        dir.deleteRecursively()
    }

    /** Only on this computer, with the real backup in tools/datos (never in the repo). Prints counts, not amounts. */
    @Test fun realBackupIfPresent() {
        val file = File("../../datos").listFiles { f -> f.name.endsWith(".mmbackup") }?.maxByOrNull { it.lastModified() }
        assumeTrue(file != null)
        val dir = createTempDir()
        try {
            val db = file!!.inputStream().use { MyFinanceImport.extractDb(it, dir) }
            DriverManager.getConnection("jdbc:sqlite:" + db.path).use { cn ->
                fun <T> q(sql: String, f: (java.sql.ResultSet) -> T): List<T> = cn.createStatement().use { st ->
                    st.executeQuery(sql).use { rs -> buildList { while (rs.next()) add(f(rs)) } }
                }
                fun java.sql.ResultSet.ln(i: Int): Long? = getLong(i).let { if (wasNull()) null else it }
                val src = object : MyFinanceImport.MfSource {
                    override fun accounts() = q(MyFinanceImport.Q_ACCOUNTS) {
                        MfAccount(it.getString(1), it.getString(2) ?: "", it.getString(3), it.getLong(4), it.getLong(5) != 0L,
                            it.getLong(6) != 0L, it.getLong(7) != 0L, it.getInt(8), it.ln(9))
                    }
                    override fun categories() = q(MyFinanceImport.Q_CATEGORIES) {
                        MfCategory(it.getString(1), it.getString(2) ?: "", it.getString(3) ?: "", it.getString(4), it.getLong(5), it.getLong(6),
                            it.getInt(7), it.getLong(8) != 0L, it.getLong(9) != 0L)
                    }
                    override fun transactions() = q(MyFinanceImport.Q_TX) {
                        MfTx(it.getString(1), it.getString(2) ?: "", it.getLong(3), it.getString(4) ?: "", it.getString(5), it.getLong(6) != 0L,
                            it.getString(7), it.getString(8))
                    }
                    override fun transfers() = q(MyFinanceImport.Q_TRANSFERS) {
                        MfTransfer(it.getString(1), it.getLong(2), it.getLong(3), it.getString(4) ?: "", it.getString(5), it.getLong(6) != 0L,
                            it.getString(7), it.getString(8))
                    }
                }
                val d = MyFinanceImport.map(src)
                val b = balances(d.accounts, d.txs)
                val total = d.accounts.filter { it.inTotal }.sumOf { b[it.id] ?: 0 }
                println("respaldo real: ${d.txs.size} movimientos, ${d.accounts.size} cuentas, ${d.categories.size} categorías, ${d.skipped} saltados, " +
                    "${d.txs.count { it.category == null && it.type != "move" }} sin categoría, desde ${d.txs.first().date} hasta ${d.txs.last().date}")
                // Same «Total» Gestor de gastos shows: the saved balances of the accounts that count (no figure written here)
                val expected = src.accounts().filter { !it.removed && !it.ignoreInBalance }.sumOf { it.balance ?: 0 }
                assertEquals(expected, total)
                // …and the «all accounts» figure under it (ignored ones too; no saved balance counts as $0)
                val all = src.accounts().filter { !it.removed }.sumOf { it.balance ?: 0 }
                assertEquals(all, d.accounts.sumOf { b[it.id] ?: 0 })
                assertTrue(d.txs.size > 6000)
            }
        } finally { dir.deleteRecursively() }
    }
}
