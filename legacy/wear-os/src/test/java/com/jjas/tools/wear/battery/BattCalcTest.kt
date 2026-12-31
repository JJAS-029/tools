package com.jjas.tools.wear.battery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToLong

/** Same cases as scripts/test_battcalc.mjs (Fit 3 version). */
class BattCalcTest {
    private val t0 = Calendar.getInstance().apply {
        set(2026, Calendar.NOVEMBER, 18, 8, 0, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis // Wednesday 8:00

    @Test
    fun bikeEstimate() {
        var b = bikeCharge(Bike(), t0)
        b = b.copy(trips = listOf(Trip(8.0, t0 + HOUR), Trip(8.0, t0 + 10 * HOUR), Trip(3.0, t0 + DAY)))
        val s = bikeState(b, t0 + 2 * DAY)
        assertEquals(19.0, s.used, 0.0)
        assertEquals(31.0, s.remaining, 0.0)
        assertEquals(62, s.pct)
        assertEquals(9.5, s.daily, 0.0)
        assertEquals(listOf(5, 4, 5, 10), s.left) // 31 km left: 6.0, 6.4, 6.0 and 3.0 km routes
        assertTrue(abs(s.etaTs - (t0 + 2 * DAY + (31 / 9.5 * DAY).roundToLong())) < 1000)

        // Recharging learns the average and resets the trips.
        b = bikeCharge(b, t0 + 2 * DAY)
        assertEquals(9.5, b.avgDaily, 0.0)
        assertEquals(0, b.trips.size)
        assertTrue(bikeState(b, t0 + 2 * DAY + HOUR).etaTs > 0)

        // Never below 0.
        b = b.copy(trips = listOf(Trip(60.0, t0)))
        assertEquals(0, bikeState(b, t0 + 3 * DAY).pct)
    }

    @Test
    fun routesWithDecimalsAndOldDataMigrated() {
        val old = listOf(Use("Trabajo", 8.0), Use("Casa Koala", 5.0), Use("Mandados", 3.0))
        val m = migrateUses(old)
        assertEquals(listOf("Ida al trabajo", "Regreso del trabajo", "Casa Koala", "Mandados"), m.map { it.n })
        assertEquals(6.4, m[1].km, 0.0)
        assertEquals(5.0, m[2].km, 0.0) // your own km for the others are kept
        assertEquals(m, migrateUses(m)) // only once
        val b = bikeAddTrip(bikeCharge(Bike(), t0), 1, t0 + HOUR)
        assertEquals(6.4, b.trips.last().km, 0.0)
    }

    @Test
    fun noEtaWithoutData() {
        val b = bikeAddTrip(bikeCharge(Bike(), t0), 0, t0)
        assertEquals(0L, bikeState(b, t0 + HOUR).etaTs)
    }

    @Test
    fun tripsMergeAndUndo() {
        var b = Bike()
        repeat(MAX_TRIPS + 3) { b = bikeAddTrip(b, 3, t0) } // 13 x 3 km (Mandados)
        assertEquals(MAX_TRIPS, b.trips.size)
        assertEquals(39.0, bikeState(b, t0).used, 0.0)
        assertEquals(t0, b.chargeTs) // first trip assumes a full charge
        b = bikeUndo(b)
        assertEquals(36.0, bikeState(b, t0).used, 0.0)
    }

    @Test
    fun watchEstimate() {
        var w = watchCharge(WatchBat(), 100, t0)
        val ws = watchState(w, 76, t0 + 24 * HOUR)
        assertEquals(1.0, ws.rate, 0.0)
        assertTrue(ws.measured)
        assertEquals(76L, Math.round(ws.hoursLeft))

        w = watchCharge(WatchBat(), 100, t0)
        assertEquals(0L, watchState(w, 99, t0 + HOUR).etaTs)

        w = watchCharge(w, 70, t0 + 30 * HOUR) // 30% in 30 h = 1 %/h
        assertEquals(1.0, w.rate, 0.0)
        assertEquals(100L, Math.round(watchState(w, 100, t0 + 30 * HOUR + 600_000).hoursLeft))
    }

    @Test
    fun formats() {
        assertEquals("hoy 18:00", fmtWhen(t0 + 10 * HOUR, t0))
        assertEquals("mañana 09:30", fmtWhen(t0 + DAY + 90 * 60_000, t0))
        assertEquals("vie 08:00", fmtWhen(t0 + 2 * DAY, t0))
        assertEquals("2 d 5 h", fmtDur(53 * HOUR))
        assertEquals("40 min", fmtDur(40 * 60_000))
        assertEquals("12.5", fmtKm(12.5))
        assertEquals("8", fmtKm(8.0))
        assertEquals(0xFFFFB4AB, levelColor(15))
    }

    @Test
    fun ridesLogTheirRealKm() {
        val t = 1_000_000_000L
        val b = bikeCharge(Bike(rangeKm = 50), t)
        assertEquals(b, bikeAddKm(b, 0.1, t + 1)) // too short: not logged
        val after = bikeAddKm(b, 7.46, t + 2)
        assertEquals(7.5, after.trips.last().km, 0.001)
        assertEquals(b.totalTrips + 1, after.totalTrips)
        // Warns once when crossing 25 %: 50 km range, 36 used = 28 %, +2 = 24 %.
        val near = (1..4).fold(b) { x, i -> bikeAddKm(x, 9.0, t + 10 + i) }
        assertEquals(false, bikeNeedsCharge(b, near, t + 20))
        val low = bikeAddKm(near, 2.0, t + 30)
        assertEquals(true, bikeNeedsCharge(near, low, t + 30))
        assertEquals(false, bikeNeedsCharge(low, bikeAddKm(low, 1.0, t + 40), t + 40))
    }
}
