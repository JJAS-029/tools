package com.jjas.tools.wear.battery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneRideCalcTest {
    // What the phone sends (phone/app rides/RideCalc.kt ridesToJson).
    private val json = """{"rides":[
        {"id":"m","start":1000,"end":1380000,"km":5.83,"app":"com.sec.android.app.shealth"},
        {"id":"t","start":5000000,"end":7160000,"km":9.42,"app":"com.sec.android.app.shealth"},
        {"id":"x","start":8000000,"end":8060000,"km":0.05,"app":"com.sec.android.app.shealth"}]}"""

    @Test
    fun readsWhatThePhoneSends() {
        val r = parsePhoneRides(json)
        assertEquals(3, r.size)
        assertEquals(9.42, r[1].km, 0.0)
        assertTrue(parsePhoneRides("{}").isEmpty())
    }

    @Test
    fun logsEachRideOnceAndOnlyAfterTheCharge() {
        val r = parsePhoneRides(json)
        assertEquals(listOf("m", "t"), newPhoneRides(r, emptySet(), 0).map { it.id }) // "x" is too short
        assertEquals(listOf("t"), newPhoneRides(r, setOf("m"), 0).map { it.id }) // already logged
        assertEquals(listOf("t"), newPhoneRides(r, emptySet(), 2_000_000).map { it.id }) // "m" was before charging
    }

    @Test
    fun aRideKeepsItsOwnTime() {
        val b = bikeAddKm(Bike(chargeTs = 1), 9.42, 7_160_000)
        assertEquals(7_160_000, b.trips.last().ts)
        assertEquals(9.4, b.trips.last().km, 0.0)
    }
}
