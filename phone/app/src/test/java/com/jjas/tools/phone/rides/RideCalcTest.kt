package com.jjas.tools.phone.rides

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class RideCalcTest {
    private val a = PhoneRide("a", 1_000, 1_000 + 23 * 60_000, 5.83, "com.sec.android.app.shealth")
    private val b = PhoneRide("b", 10_000_000, 10_000_000 + 36 * 60_000, 9.416, "com.sec.android.app.shealth")

    @Test
    fun roundTripsThroughJson() {
        val back = ridesFromJson(ridesToJson(listOf(b, a)))
        assertEquals(listOf("a", "b"), back.map { it.id }) // oldest first
        assertEquals(9.42, back[1].km, 0.0)
        assertTrue(ridesFromJson("basura").isEmpty())
    }

    @Test
    fun mergeKeepsOnePerRide() {
        val fixed = a.copy(km = 6.1) // Samsung Health corrected it
        val m = mergeRides(listOf(a, b), listOf(fixed))
        assertEquals(2, m.size)
        assertEquals(6.1, m.first { it.id == "a" }.km, 0.0)
        val many = (1..40).map { PhoneRide("r$it", it * 1000L, it * 1000L + 1, 1.0, "") }
        assertEquals(MAX_SENT, mergeRides(emptyList(), many).size)
        assertEquals("r40", mergeRides(emptyList(), many).last().id)
    }

    @Test
    fun describesARide() {
        val r = PhoneRide("x", 0, 36 * 60_000, 9.416, "")
        assertEquals("1/1 00:00 · 9.4 km · 36 min", rideLine(r, ZoneOffset.UTC))
    }

    @Test
    fun onlyNewOrChangedRidesCount() {
        assertEquals(0, changedRides(listOf(a, b), listOf(a, b))) // nothing new: no write, no send
        assertEquals(1, changedRides(listOf(a), listOf(a, b)))
        assertEquals(1, changedRides(listOf(a, b), listOf(a.copy(km = 6.1)))) // Samsung Health corrected it
    }
}
