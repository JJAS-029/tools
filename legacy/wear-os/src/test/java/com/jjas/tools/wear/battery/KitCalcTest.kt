package com.jjas.tools.wear.battery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KitCalcTest {
    @Test
    fun odometerAddsUpRidesAndUndo() {
        val t = 1_000_000_000L
        var b = bikeCharge(Bike(rangeKm = 50), t)
        assertEquals(0.0, bikeOdo(b), 0.001)
        b = bikeAddKm(b, 7.4, t + 1)
        b = bikeAddKm(b, 12.0, t + 2)
        assertEquals(19.4, bikeOdo(b), 0.001)
        assertEquals(7.4, bikeOdo(bikeUndo(b)), 0.001)
        // A new charge empties the trips but keeps the odometer.
        assertEquals(19.4, bikeOdo(bikeCharge(b, t + 3)), 0.001)
        // Before the odometer existed: it starts from the current trips.
        assertEquals(15.0, bikeOdo(Bike(trips = listOf(Trip(8.0, 1), Trip(7.0, 2)))), 0.001)
    }

    @Test
    fun partsWearAndWarnOnce() {
        val tires = Part("tires", "Aire llantas", 100)
        assertEquals("Faltan 40 km", fmtLeft(partState(tires, 60.0)))
        assertEquals(60, partState(tires, 60.0).wear)
        assertTrue(partState(tires, 100.0).due)
        assertEquals("Pasado por 12 km", fmtLeft(partState(tires, 112.0)))
        val parts = defaultParts()
        assertEquals(listOf("tires"), newlyDue(parts, 95.0, 103.0).map { it.id })
        assertTrue(newlyDue(parts, 103.0, 110.0).isEmpty()) // already due: no second warning
        val after = serviced(parts, "tires", 110.0)
        assertEquals("Faltan 100 km", fmtLeft(partState(after.first(), 110.0)))
    }

    @Test
    fun checklistResetsDaily() {
        assertEquals(setOf(0, 2), checksFor(10, 10, setOf(0, 2)))
        assertEquals(emptySet<Int>(), checksFor(11, 10, setOf(0, 2)))
    }
}
