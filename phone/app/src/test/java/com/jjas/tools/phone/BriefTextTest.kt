package com.jjas.tools.phone

import com.jjas.tools.phone.brief.BriefData
import com.jjas.tools.phone.brief.BriefText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BriefTextTest {
    @Test fun morningFull() {
        val (title, lines) = BriefText.build(BriefData(night = false, nowTemp = 14, nowCode = 3, max = 24, min = 9, rain = 60, uv = 8.4,
            sleepMin = 430, watchBat = 72, watchAgeMin = 30, phoneBat = 95, bikePct = 60, bikeKm = 30, cardCents = 4500))
        assertEquals("Buenos días", title)
        assertEquals(listOf(
            "14° y nublado ahora. Máx 24°, mín 9°. Lluvia 60 %: lleva paraguas. UV muy alto (8): bloqueador.",
            "Dormiste 7 h 10 min.",
            "Pilas: reloj 72 %, cel 95 %, bici 60 % (~30 km).",
            "Tarjeta MI: $45.00 (9 viajes)."), lines)
    }

    @Test fun morningMissingDataIsLeftOut() {
        val (_, lines) = BriefText.build(BriefData(night = false, phoneBat = 50, cardCents = 700, watchBat = 40, watchAgeMin = 200))
        assertEquals(listOf("Pilas: reloj ~40 % (hace 3 h), cel 50 %.", "Tarjeta MI: $7.00, recárgala."), lines)
    }

    @Test fun nightOnlyLowBatteries() {
        val (title, lines) = BriefText.build(BriefData(night = true, steps = 8432, ridesToday = 2, bikeKmToday = 12.34,
            spendCents = 35020, spendN = 4, code = 61, max = 22, min = 10, rain = 45,
            watchBat = 28, phoneBat = 80, bikePct = 20, bikeKm = 9))
        assertEquals("Resumen del día", title)
        assertEquals(listOf(
            "Hoy: 8,432 pasos · 12.3 km en bici.",
            "Gastaste $350.20 en 4 movimientos.",
            "Mañana con lluvia. Máx 22°, mín 10°. Lluvia 45 %: deja el paraguas a la mano.",
            "A cargar: reloj 28 %, bici 20 % (~9 km)."), lines)
    }

    @Test fun nightNothingToCharge() {
        val (_, lines) = BriefText.build(BriefData(night = true, watchBat = 80, phoneBat = 20, phoneCharging = true))
        assertEquals(listOf("Las pilas aguantan para mañana."), lines)
    }

    @Test fun agendaShowsThreeAndCountsTheRest() {
        val (_, m) = BriefText.build(BriefData(night = false, agenda = listOf("Día festivo", "10:00 Dentista", "13:30 Junta", "18:00 Gym", "20:00 Cena")))
        assertEquals(listOf("Agenda: Día festivo, 10:00 Dentista, 13:30 Junta y 2 más."), m)
        val (_, n) = BriefText.build(BriefData(night = true, agenda = listOf("9:00 Dentista")))
        assertEquals(listOf("Agenda de mañana: 9:00 Dentista.", "Las pilas aguantan para mañana."), n)
    }

    @Test fun spokenHasNoSymbols() {
        val s = BriefText.spoken("Resumen del día", listOf("Gastaste $350.20 en 4 movimientos.", "Dormiste 7 h 10 min.", "Máx 22°, mín 10°. Lluvia 45 %.", "Pilas: bici 60 % (~30 km)."))
        assertEquals("Resumen del día. Gastaste 350 pesos con 20 en 4 movimientos. Dormiste 7 horas 10 minutos. máxima 22 grados, mínima 10 grados. Lluvia 45 por ciento. Pilas: bici 60 por ciento (unos 30 kilómetros).", s)
        assertFalse(s.contains("$"))
    }

    @Test fun spendingOnlyMoneyOut() {
        assertEquals(35020L, BriefText.outCents("Compra aprobada", "Compraste $350.20 en OXXO con tu tarjeta"))
        assertEquals(120000L, BriefText.outCents("Nu", "Hiciste un cargo de $1,200 en Amazon"))
        assertEquals(50000L, BriefText.outCents("Transferencia", "Transferiste $500.00 a Juan"))
        assertNull(BriefText.outCents("Depósito", "Te depositaron $2,000.00"))
        assertNull(BriefText.outCents("Recibimos tu pago", "Recibimos tu pago de $3,000.00"))
        assertNull(BriefText.outCents("Compra rechazada", "Tu compra de $99.00 fue rechazada"))
        assertNull(BriefText.outCents("Compra", "Sin monto"))
        assertTrue(BriefText.outCents("Retiro", "Retiraste $400 en cajero")!! == 40000L)
    }

    @Test fun airLimitAndWeek() {
        assertEquals("buena", BriefText.aqiLabel(42)); assertEquals("mala", BriefText.aqiLabel(160)); assertNull(BriefText.aqiLabel(null))
        assertEquals("30 min más que tu semana", BriefText.vsWeek(430, 400, true))
        assertEquals("20 % menos que tu semana", BriefText.vsWeek(8000, 10000, false))
        assertEquals("igual que tu semana", BriefText.vsWeek(10100, 10000, false))
        assertNull(BriefText.vsWeek(5000, null, false))
        val (_, m) = BriefText.build(BriefData(night = false, nowTemp = 14, max = 20, min = 8, aqi = 130, limitCents = 100000))
        assertEquals(listOf("14° ahora. Máx 20°, mín 8°. Aire mala para sensibles (130): mejor sin bici.", "Hoy puedes gastar $1,000.00."), m)
        val (_, n) = BriefText.build(BriefData(night = true, spendCents = 120000, spendN = 2, limitCents = 100000))
        assertEquals("Gastaste $1,200.00 en 2 movimientos, $200.00 arriba de tu límite.", n[0])
    }

    @Test fun nightMentionsPendingReview() {
        val (_, n) = BriefText.build(BriefData(night = true, pendingN = 3))
        assertEquals("Tienes 3 movimientos del banco por revisar.", n[0])
    }
}
