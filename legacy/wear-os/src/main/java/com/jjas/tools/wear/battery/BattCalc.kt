package com.jjas.tools.wear.battery

import java.util.Calendar
import kotlin.math.floor
import kotlin.math.max

/**
 * Battery estimates (e-bike and watch). Pure functions with no Android imports, so
 * they run in plain JUnit tests. Ported from the Fit 3 version (common/battcalc.js).
 */
const val DAY = 86_400_000L
const val HOUR = 3_600_000L
const val MAX_TRIPS = 10 // older trips get merged; only the recent ones matter for undo

/** A quick route: tap it to log its km (decimals: 6.4 km). */
data class Use(val n: String, val km: Double)

/**
 * Work there and back differ (one-way streets and crossings): 6.0 km in the morning,
 * 6.4 km back, measured by Samsung Health on 2026-12-03.
 */
val DEFAULT_USES = listOf(Use("Ida al trabajo", 6.0), Use("Regreso del trabajo", 6.4), Use("Casa Koala", 6.0), Use("Mandados", 3.0))

/** Saved routes of the old version ("Trabajo" both ways, whole km) → the new ones; the rest kept. */
fun migrateUses(saved: List<Use>): List<Use> =
    if (saved.map { it.n } == listOf("Trabajo", "Casa Koala", "Mandados")) DEFAULT_USES.take(2) + saved.drop(1) else saved
data class Trip(val km: Double, val ts: Long)

data class Bike(
    val rangeKm: Int = 50,
    val chargeTs: Long = 0,
    val trips: List<Trip> = emptyList(), // since the last charge
    val uses: List<Use> = DEFAULT_USES,
    val avgDaily: Double = 0.0, // km/day learned in previous charges
    val totalTrips: Int = 0, // all-time counter (the Koala gets happy with new trips)
    val odoKm: Double = -1.0, // odometer for Bici Kit (-1 = not started: the current charge's km)
)

/** Total km ridden (Bici Kit). Before the odometer existed, it starts from this charge's trips. */
fun bikeOdo(b: Bike): Double = if (b.odoKm >= 0) b.odoKm else round1(b.trips.sumOf { it.km })

data class WatchBat(
    val chargeTs: Long = 0,
    val chargeLevel: Int = 100,
    val rate: Double = 0.0, // %/hour learned
)

data class BikeState(
    val charged: Boolean,
    val used: Double,
    val remaining: Double,
    val pct: Int,
    val daily: Double,
    val etaTs: Long,
    val sinceMs: Long,
    val left: List<Int>, // trips left for each use
)

data class WatchState(
    val level: Int,
    val charged: Boolean,
    val rate: Double,
    val measured: Boolean,
    val hoursLeft: Double,
    val etaTs: Long,
    val sinceMs: Long,
)

fun round1(x: Double) = Math.round(x * 10) / 10.0
private fun round2(x: Double) = Math.round(x * 100) / 100.0

fun bikeState(b: Bike, now: Long): BikeState {
    val used = b.trips.sumOf { it.km }
    val remaining = max(0.0, b.rangeKm - used)
    val pct = if (b.rangeKm > 0) Math.round(remaining / b.rangeKm * 100).toInt() else 0
    val days = if (b.chargeTs > 0) (now - b.chargeTs).toDouble() / DAY else 0.0
    // Daily average: this charge's (after a full day) or the learned one.
    val daily = when {
        days >= 1 && used > 0 -> used / days
        b.avgDaily > 0 -> b.avgDaily
        else -> 0.0
    }
    return BikeState(
        charged = b.chargeTs > 0,
        used = round1(used),
        remaining = round1(remaining),
        pct = pct,
        daily = round1(daily),
        etaTs = if (daily > 0) now + (remaining / daily * DAY).toLong() else 0,
        sinceMs = if (b.chargeTs > 0) now - b.chargeTs else 0,
        left = b.uses.map { if (it.km > 0) floor(remaining / it.km).toInt() else 0 },
    )
}

/** Records a 100% charge: learns the daily average of the charge that ends. */
fun bikeCharge(b: Bike, now: Long): Bike {
    val s = bikeState(b, now)
    val days = if (b.chargeTs > 0) (now - b.chargeTs).toDouble() / DAY else 0.0
    var avg = b.avgDaily
    if (days >= 1 && s.used > 0) {
        val cycle = s.used / days
        avg = if (avg > 0) round1(avg * 0.5 + cycle * 0.5) else round1(cycle)
    }
    return b.copy(chargeTs = now, trips = emptyList(), avgDaily = avg)
}

/** Adds a trip of use [idx]. The first trip ever assumes the bike started full. */
fun bikeAddTrip(b: Bike, idx: Int, now: Long): Bike {
    val use = b.uses.getOrNull(idx) ?: return b
    return bikeAddKm(b, use.km, now)
}

const val MIN_RIDE_KM = 0.2 // shorter rides (a test, a parking lap) aren't logged
const val CHARGE_WARN_PCT = 25 // "carga la bici" at this level or less

/** A ride measured by the watch (GPS): logs its real km. */
fun bikeAddKm(b: Bike, km: Double, now: Long): Bike {
    if (km < MIN_RIDE_KM) return b
    val trips = (b.trips + Trip(round1(km), now)).toMutableList()
    if (trips.size > MAX_TRIPS) {
        val a = trips.removeAt(0)
        trips[0] = Trip(a.km + trips[0].km, trips[0].ts)
    }
    return b.copy(
        chargeTs = if (b.chargeTs > 0) b.chargeTs else now,
        trips = trips,
        totalTrips = b.totalTrips + 1,
        odoKm = round1(bikeOdo(b) + km),
    )
}

/** True when this trip took the bike to the charge warning (only once: it was above before). */
fun bikeNeedsCharge(before: Bike, after: Bike, now: Long): Boolean {
    if (after.chargeTs == 0L) return false
    val was = bikeState(before, now).pct
    val now2 = bikeState(after, now).pct
    return was > CHARGE_WARN_PCT && now2 <= CHARGE_WARN_PCT
}

fun bikeUndo(b: Bike): Bike =
    if (b.trips.isEmpty()) b else b.copy(
        trips = b.trips.dropLast(1),
        totalTrips = max(0, b.totalTrips - 1),
        odoKm = round1(max(0.0, bikeOdo(b) - b.trips.last().km)),
    )

/**
 * Watch state from its real level. The rate (%/hour) is measured since the last
 * full charge; if too little time has passed, it uses the learned one.
 */
fun watchState(w: WatchBat, level: Int, now: Long): WatchState {
    val hours = if (w.chargeTs > 0) (now - w.chargeTs).toDouble() / HOUR else 0.0
    val drop = w.chargeLevel - level
    var rate = 0.0
    var measured = false
    if (hours >= 2 && drop >= 3) {
        rate = drop / hours
        measured = true
    } else if (w.rate > 0) {
        rate = w.rate
    }
    return WatchState(
        level = level,
        charged = w.chargeTs > 0,
        rate = round2(rate),
        measured = measured,
        hoursLeft = if (rate > 0) level / rate else 0.0,
        etaTs = if (rate > 0) now + (level / rate * HOUR).toLong() else 0,
        sinceMs = if (w.chargeTs > 0) now - w.chargeTs else 0,
    )
}

/** Keeps the measured rate as "learned" if it is reliable (6+ hours of data). */
fun watchLearn(w: WatchBat, level: Int, now: Long): WatchBat {
    val s = watchState(w, level, now)
    if (s.measured && (now - w.chargeTs).toDouble() / HOUR >= 6) {
        return w.copy(rate = if (w.rate > 0) round2(w.rate * 0.5 + s.rate * 0.5) else s.rate)
    }
    return w
}

fun watchCharge(w: WatchBat, level: Int, now: Long): WatchBat =
    watchLearn(w, level, now).copy(chargeTs = now, chargeLevel = level)

// ---------- Text formats ----------
private val DAYS = listOf("dom", "lun", "mar", "mié", "jue", "vie", "sáb")

/** "hoy 18:00", "mañana 09:30", "jue 18:00" or "en 9 días". */
fun fmtWhen(ts: Long, now: Long): String {
    if (ts == 0L) return "--"
    val start = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val d = Calendar.getInstance().apply { timeInMillis = ts }
    val dayDiff = floor((ts - start).toDouble() / DAY).toInt()
    val hm = "%02d:%02d".format(d.get(Calendar.HOUR_OF_DAY), d.get(Calendar.MINUTE))
    return when {
        dayDiff <= 0 -> "hoy $hm"
        dayDiff == 1 -> "mañana $hm"
        dayDiff < 7 -> "${DAYS[d.get(Calendar.DAY_OF_WEEK) - 1]} $hm"
        else -> "en $dayDiff días"
    }
}

/** "2 d 5 h", "5 h", "40 min". */
fun fmtDur(ms: Long): String {
    val mins = Math.round(ms / 60000.0)
    if (mins < 60) return "$mins min"
    val h = mins / 60
    if (h < 24) return "$h h"
    return "${h / 24} d ${h % 24} h"
}

/** "8", "12.5" (no trailing ".0"). */
fun fmtKm(x: Double): String {
    val r = round1(x)
    return if (r == floor(r)) r.toLong().toString() else r.toString()
}

/** Ring color by level (M3: teal / amber / error), as ARGB. */
fun levelColor(pct: Int): Long = when {
    pct > 50 -> 0xFF80D5D0
    pct > 20 -> 0xFFFFD27A
    else -> 0xFFFFB4AB
}
