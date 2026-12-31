package com.jjas.tools.phone.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class LogicTest {
    @Test fun movementsFromNotices() {
        assertEquals("out" to 35020L, Logic.bankMovement("Compra aprobada", "Compraste $350.20 en OXXO con tu tarjeta"))
        assertEquals("in" to 200000L, Logic.bankMovement("Depósito", "Te depositaron $2,000.00"))
        assertEquals("in" to 50000L, Logic.bankMovement("Transferencia recibida", "Recibiste $500 de Juan Pérez"))
        assertNull(Logic.bankMovement("Recibimos tu pago", "Recibimos tu pago de $3,000.00"))
        assertNull(Logic.bankMovement("Compra rechazada", "Tu compra de $99.00 fue rechazada"))
        assertNull(Logic.bankMovement("Compra", "sin monto"))
    }

    @Test fun merchants() {
        assertEquals("OXXO", Logic.merchant("Compra aprobada", "Compraste $350.20 en OXXO con tu tarjeta"))
        assertEquals("AMAZON MX", Logic.merchant("Nu", "Hiciste un cargo de $1,200 en AMAZON MX."))
        assertEquals("UBER TRIP", Logic.merchant("Cargo", "Cargo por $89.00 en UBER TRIP con terminación 1234"))
        assertEquals("", Logic.merchant("Depósito", "Te depositaron $2,000.00 en tu cuenta"))
        assertEquals("oxxo suc", Logic.merchantKey("OXXO SUC 123"))
        assertEquals("uber trip", Logic.merchantKey("UBER *TRIP"))
    }

    @Test fun guessesAccount() {
        val a = listOf(Account("1", "Nu débito", "", 0, "debit", 0, true, false, 0), Account("2", "Santander", "", 0, "debit", 0, true, false, 1))
        assertEquals("1", Logic.guessAccount("Nu", a))
        assertEquals("2", Logic.guessAccount("Santander", a))
        assertNull(Logic.guessAccount("Klar", a))
    }

    @Test fun charts() {
        val txs = listOf(
            Tx("a", "in", 1000_00, "s", date = "2026-11-02", category = "pay"), Tx("b", "out", 400_00, "s", date = "2026-11-10", category = "food"),
            Tx("c", "out", 100_00, "s", date = "2026-12-01", category = "food"), Tx("d", "out", 50_00, "s", date = "2026-12-02", category = "bus"),
            Tx("e", "move", 300_00, "s", toAccount = "save", date = "2026-12-03"),
        )
        val ms = Logic.months(txs, "2026-12", 3)
        assertEquals(listOf("2026-10", "2026-11", "2026-12"), ms.map { it.ym })
        assertEquals(600_00L, ms[1].saved); assertEquals(-150_00L, ms[2].saved)
        assertEquals("2025-12", Logic.prevYm("2026-01"))
        val acc = listOf(Account("s", "Nu", "", 0, "debit", 0, true, false, 0), Account("save", "Ahorro", "", 0, "savings", 1000_00, true, false, 1))
        assertEquals(listOf("2026-11" to 1000_00L, "2026-12" to 1300_00L), Logic.balanceByMonth(acc, txs, setOf("save"), "2026-12", 2))
        assertEquals(listOf<Pair<String?, Long>>("food" to 100_00L, "bus" to 50_00L), Logic.byCategory(txs, "2026-12"))
    }

    @Test fun auditCases() {
        // the balance isn't the movement
        assertEquals("out" to 120_00L, Logic.bankMovement("Compra", "Saldo disponible $15,000.00 tras compra de $120.00 en OXXO"))
        // «en» says the store better than «de»
        assertEquals("CFE", Logic.merchant("Pago", "Pago de servicios por $400 en CFE"))
        assertEquals("ATM", Logic.merchant("Retiro", "Retiro de efectivo por $500 en ATM"))
        // paying your own card is neither
        assertNull(Logic.bankMovement("Pago", "Pago de tu tarjeta de crédito por $5,000"))
        assertNull(com.jjas.tools.phone.brief.BriefText.outCents("Pago", "Pago de tu tarjeta de crédito por $5,000"))
        // a blank account name doesn't match every bank
        assertNull(Logic.guessAccount("Nu", listOf(Account("x", "", "", 0, "debit", 0, true, false, 0))))
        // card digits never stored
        assertEquals("Compra con tarjeta **** en OXXO", Logic.mask("Compra con tarjeta 1234 en OXXO"))
        assertEquals("Cargo **** aprobado", Logic.mask("Cargo **5678 aprobado"))
    }

    @Test fun balanceByMonthMatchesBalances() {
        val acc = listOf(Account("a", "A", "", 0, "debit", 50_00, true, false, 0), Account("b", "B", "", 0, "savings", 10_00, true, false, 1))
        val txs = listOf(
            Tx("1", "in", 100_00, "a", date = "2026-08-05"), Tx("2", "move", 30_00, "a", toAccount = "b", date = "2026-10-01"),
            Tx("3", "out", 5_00, "b", date = "2026-11-20"), Tx("4", "move", 20_00, "b", toAccount = "a", amountTo = 19_00, date = "2026-12-02"),
            Tx("5", "in", 1_00, "b", date = "2027-01-01"),
        )
        val ids = setOf("a", "b")
        val got = Logic.balanceByMonth(acc, txs, ids, "2026-12", 4)
        val want = listOf("2026-09", "2026-10", "2026-11", "2026-12").map { ym -> ym to balances(acc, txs.filter { it.date.take(7) <= ym }).values.sum() }
        assertEquals(want, got)
    }

    @Test fun searchAndTodaySpending() {
        val t = Tx("1", "out", 350_50, "a", category = "food", date = "2026-12-30", note = "Tacos con Ana")
        assertTrue(Logic.matches(t, "tacos", "Comida", "Nu", null))
        assertTrue(Logic.matches(t, "comida 350", "Comida", "Nu", null))
        assertTrue(Logic.matches(t, "2026-12", "Comida", "Nu", null))
        assertFalse(Logic.matches(t, "uber", "Comida", "Nu", null))
        val zone = java.time.ZoneOffset.UTC
        val noon = java.time.LocalDate.parse("2026-12-30").atTime(12, 0).toInstant(zone).toEpochMilli()
        val txs = listOf(t, Tx("2", "out", 100_00, "a", date = "2026-12-29"), Tx("3", "in", 999_00, "a", date = "2026-12-30"),
            Tx("4", "move", 50_00, "a", toAccount = "b", date = "2026-12-30"))
        val pend = listOf(Pending(1, "Nu", "p", "out", 20_00, "OXXO", "", noon))
        assertEquals(Triple(370_50L, 2, 470_50L), Logic.spent(txs, pend, "2026-12-28", "2026-12-30", zone))
    }
}
