package com.jjas.tools.wear.metro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetroDataTest {
    @Test
    fun networkSize() {
        assertEquals(12, LINES.size)
        assertEquals(195, LINES.sumOf { it.stations.size }) // the official count (a transfer counts once per line)
        assertEquals(163, ALL_STATIONS.size) // distinct stations
        assertEquals(listOf("1", "5", "9", "A"), transfersAt("Pantitlán"))
    }

    @Test
    fun sameLine() {
        val r = findRoute("Zapata", "Eugenia")!!
        assertEquals(1, r.legs.size)
        assertEquals("3", r.legs[0].line)
        assertEquals(2, r.stops)
        assertEquals("Indios Verdes", r.legs[0].toward) // north
        assertEquals(0, r.transfers)
    }

    @Test
    fun oneTransfer() {
        val r = findRoute("Zapata", "Insurgentes")!!
        assertEquals(listOf("3", "1"), r.legs.map { it.line }) // L3 to Balderas, L1 toward Observatorio
        assertEquals("Balderas", r.legs[0].to)
        assertEquals("Observatorio", r.legs[1].toward)
        assertEquals(r.stops * MIN_PER_STOP + MIN_PER_TRANSFER, r.minutes)
        val stops = stopsOf(r)
        assertEquals(r.stops, stops.size)
        assertEquals("Insurgentes", stops.last().station)
        assertTrue(stops.first { it.station == "Balderas" }.transferHere)
    }

    @Test
    fun twoTransfers() {
        val r = findRoute("Universidad", "Ciudad Azteca")!!
        assertTrue(r.legs.size >= 2)
        assertEquals("Universidad", r.from)
        assertEquals("Ciudad Azteca", r.to)
        assertEquals("B", r.legs.last().line)
    }

    @Test
    fun legDuringTheTrip() {
        val r = findRoute("Zapata", "Insurgentes")!!
        assertEquals("3", legAt(r, 0).line)
        assertEquals("1", legAt(r, r.legs[0].stops).line) // after Balderas: L1
        assertEquals("1 viaje", plural(1, "viaje", "viajes"))
        assertEquals("6 viajes", plural(6, "viaje", "viajes"))
        assertFalse(canPay(450))
    }

    @Test
    fun noRoute() {
        assertNull(findRoute("Zapata", "Zapata"))
        assertNull(findRoute("Zapata", "Atlantis"))
    }

    @Test
    fun card() {
        assertEquals(6, tripsLeft(3300))
        assertEquals("$33.00", money(3300))
        assertEquals("$4.50", money(450))
        assertTrue(crossedLow(1000, 500))
        assertFalse(crossedLow(500, 0)) // already low: no second warning
    }
}
