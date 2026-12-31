package com.jjas.tools.wear.places

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Geodesic math for "Lugares": Haversine distance, bearing and cardinal direction.
 * No Android imports (JUnit). Ported from the Fit 3 version (common/geocalc.js).
 */
private const val RAD = Math.PI / 180
private const val EARTH_M = 6_371_000.0
const val ARRIVED_M = 40.0

private val CARD_SHORT = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")
private val CARD_LONG = listOf(
    "al norte", "al noreste", "al este", "al sureste",
    "al sur", "al suroeste", "al oeste", "al noroeste",
)

data class Place(
    val id: String,
    val name: String,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val saved: Boolean = false,
    val savedTs: Long = 0,
)

fun defaultPlaces() = listOf(
    Place("bike", "Bici"),
    Place("car", "Carro"),
    Place("koala", "Casa Koala"),
    Place("work", "Trabajo"),
    Place("park", "Parquímetro"),
)

fun haversineM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = (lat2 - lat1) * RAD
    val dLon = (lon2 - lon1) * RAD
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(lat1 * RAD) * cos(lat2 * RAD) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * EARTH_M * atan2(sqrt(a), sqrt(1 - a))
}

/** Initial compass bearing in degrees [0, 360) from point 1 to point 2. */
fun bearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Int {
    val f1 = lat1 * RAD
    val f2 = lat2 * RAD
    val dl = (lon2 - lon1) * RAD
    val y = sin(dl) * cos(f2)
    val x = cos(f1) * sin(f2) - sin(f1) * cos(f2) * cos(dl)
    val deg = (atan2(y, x) / RAD + 360) % 360
    return deg.roundToInt() % 360
}

fun octant(deg: Double): Int {
    val d = ((deg % 360) + 360) % 360
    return (d / 45).roundToInt() % 8
}

fun cardinalShort(deg: Int) = CARD_SHORT[octant(deg.toDouble())]
fun cardinalLong(deg: Int) = CARD_LONG[octant(deg.toDouble())]

/** "350 m", "1.2 km", "15 km". */
fun fmtDist(meters: Double): String {
    val m = maxOf(0.0, meters)
    if (m < 1000) return "${m.roundToInt()} m"
    val km = m / 1000
    if (km < 10) {
        val r = (km * 10).roundToInt() / 10.0
        return if (r == r.toLong().toDouble()) "${r.toLong()} km" else "$r km"
    }
    return "${km.roundToInt()} km"
}

/** Shortest signed turn (degrees, -180..180) from [from] to [to]. */
fun angleDelta(from: Float, to: Float): Float {
    var d = (to - from) % 360f
    if (d > 180f) d -= 360f
    if (d < -180f) d += 360f
    return d
}

// ---------- Distance of a route from GPS fixes (bike rides tracked by another app) ----------
data class RouteTrack(
    val meters: Double = 0.0,
    val lat: Double = Double.NaN,
    val lon: Double = Double.NaN,
    val ts: Long = 0,
)

const val FIX_MAX_ACC_M = 30f // fuzzier fixes are skipped
const val FIX_MIN_STEP_M = 3.0 // GPS jitter while stopped
const val FIX_MAX_SPEED_MS = 25.0 // 90 km/h: anything faster is a GPS jump

/** Adds a GPS fix to the route; imprecise fixes, jitter and impossible jumps don't count. */
fun addFix(t: RouteTrack, lat: Double, lon: Double, accuracy: Float, ts: Long): RouteTrack {
    if (accuracy > FIX_MAX_ACC_M) return t
    if (t.lat.isNaN()) return t.copy(lat = lat, lon = lon, ts = ts)
    val d = haversineM(t.lat, t.lon, lat, lon)
    if (d < FIX_MIN_STEP_M) return t
    val dt = (ts - t.ts) / 1000.0
    if (dt > 0 && d / dt > FIX_MAX_SPEED_MS) return t
    return RouteTrack(t.meters + d, lat, lon, ts)
}
