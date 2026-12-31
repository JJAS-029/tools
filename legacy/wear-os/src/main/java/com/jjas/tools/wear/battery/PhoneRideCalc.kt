package com.jjas.tools.wear.battery

import org.json.JSONObject

/** Data Layer path of the rides the phone sends (same as phone/app rides/RideCalc.kt). */
const val RIDES_PATH = "/bike/rides"

/** A bike ride the phone read from Health Connect: real km measured by Samsung Health. */
data class PhoneRide(val id: String, val start: Long, val end: Long, val km: Double)

fun parsePhoneRides(json: String): List<PhoneRide> = runCatching {
    val a = JSONObject(json).getJSONArray("rides")
    (0 until a.length()).map { i ->
        a.getJSONObject(i).let { PhoneRide(it.getString("id"), it.getLong("start"), it.getLong("end"), it.getDouble("km")) }
    }
}.getOrDefault(emptyList())

/**
 * The rides to log now: not logged before ([seen]), long enough, and after the last
 * charge (a ride from before charging doesn't drain the current battery). Oldest first.
 */
fun newPhoneRides(rides: List<PhoneRide>, seen: Set<String>, chargeTs: Long): List<PhoneRide> =
    rides.filter { it.id !in seen && it.km >= MIN_RIDE_KM && (chargeTs == 0L || it.end >= chargeTs) }.sortedBy { it.end }
