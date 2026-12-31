package com.jjas.tools.wear.places

import org.junit.Assert.assertEquals
import org.junit.Test

class GeoCalcTest {
    // Zócalo -> Ángel de la Independencia (CDMX), about 3.4 km west-southwest.
    private val zLat = 19.4326
    private val zLon = -99.1332
    private val aLat = 19.4270
    private val aLon = -99.1677

    @Test
    fun distanceAndBearing() {
        val d = haversineM(zLat, zLon, aLat, aLon)
        assertEquals(3670.0, d, 60.0)
        val b = bearingDeg(zLat, zLon, aLat, aLon)
        assertEquals(260.0, b.toDouble(), 3.0)
        assertEquals("O", cardinalShort(b))
        assertEquals("al oeste", cardinalLong(b))
        assertEquals(0.0, haversineM(zLat, zLon, zLat, zLon), 0.001)
    }

    @Test
    fun cardinals() {
        assertEquals("N", cardinalShort(0))
        assertEquals("N", cardinalShort(359))
        assertEquals("NE", cardinalShort(40))
        assertEquals("SO", cardinalShort(225))
    }

    @Test
    fun formats() {
        assertEquals("350 m", fmtDist(349.6))
        assertEquals("1.2 km", fmtDist(1234.0))
        assertEquals("2 km", fmtDist(2010.0))
        assertEquals("15 km", fmtDist(15_400.0))
    }

    @Test
    fun shortestTurn() {
        assertEquals(20f, angleDelta(350f, 10f), 0.001f)
        assertEquals(-20f, angleDelta(10f, 350f), 0.001f)
        assertEquals(90f, angleDelta(0f, 90f), 0.001f)
    }

    @Test
    fun routeDistanceSkipsBadFixes() {
        val lat = 19.4326
        var t = addFix(RouteTrack(), lat, -99.1332, 8f, 0)
        assertEquals(0.0, t.meters, 0.01)
        // ~111 m north in 20 s (20 km/h): counts.
        t = addFix(t, lat + 0.001, -99.1332, 8f, 20_000)
        assertEquals(111.2, t.meters, 1.0)
        // Imprecise fix (50 m): skipped. Jitter (1 m): skipped.
        assertEquals(t, addFix(t, lat + 0.002, -99.1332, 50f, 40_000))
        assertEquals(t, addFix(t, lat + 0.001000009, -99.1332, 8f, 40_000))
        // 1 km in 5 s: a GPS jump, skipped.
        assertEquals(t, addFix(t, lat + 0.010, -99.1332, 8f, 25_000))
    }
}
