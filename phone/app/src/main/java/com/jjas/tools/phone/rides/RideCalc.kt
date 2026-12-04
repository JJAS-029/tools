package com.jjas.tools.phone.rides

import org.json.JSONArray
import org.json.JSONObject

/**
 * A bike ride as Health Connect has it (recorded by Samsung Health or any app), with
 * the distance that app measured. Sent to the watch so the bike battery uses the
 * real km instead of the estimated route. Pure logic (org.json only) for JUnit.
 */
data class PhoneRide(val id: String, val start: Long, val end: Long, val km: Double, val app: String)

/** The Data Layer path both apps use. */
const val RIDES_PATH = "/bike/rides"
const val ASK_PATH = "/bike/ask"

/** Keep the newest rides (the watch skips the ones it already logged). */
const val MAX_SENT = 30

fun ridesToJson(rides: List<PhoneRide>): String = JSONObject().put("rides", JSONArray().apply {
    rides.sortedBy { it.end }.takeLast(MAX_SENT).forEach {
        put(JSONObject().put("id", it.id).put("start", it.start).put("end", it.end)
            .put("km", Math.round(it.km * 100) / 100.0).put("app", it.app))
    }
}).toString()

fun ridesFromJson(json: String): List<PhoneRide> = runCatching {
    val a = JSONObject(json).optJSONArray("rides") ?: JSONArray()
    (0 until a.length()).map { i ->
        a.getJSONObject(i).let { PhoneRide(it.getString("id"), it.getLong("start"), it.getLong("end"), it.getDouble("km"), it.optString("app")) }
    }
}.getOrDefault(emptyList())

/** Merges newly read rides into the ones already known (same id = same ride, the new data wins). */
fun mergeRides(known: List<PhoneRide>, fresh: List<PhoneRide>): List<PhoneRide> =
    (known.associateBy { it.id } + fresh.associateBy { it.id }).values.sortedBy { it.end }.takeLast(MAX_SENT)

/** How many of [fresh] are new or changed compared with [known] (0 = nothing to save or send). */
fun changedRides(known: List<PhoneRide>, fresh: List<PhoneRide>): Int {
    val k = known.associateBy { it.id }
    return fresh.count { f -> k[f.id]?.let { Math.abs(it.km - f.km) >= 0.005 || it.end != f.end } ?: true }
}

/** "Hoy 18:06 · 9.4 km · 36 min". */
fun rideLine(r: PhoneRide, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
    val d = java.time.Instant.ofEpochMilli(r.start).atZone(zone)
    val today = java.time.LocalDate.now(zone)
    val day = when (d.toLocalDate()) {
        today -> "Hoy"
        today.minusDays(1) -> "Ayer"
        else -> "%d/%d".format(d.dayOfMonth, d.monthValue)
    }
    return "$day %02d:%02d · %s km · %d min".format(d.hour, d.minute,
        "%.1f".format(java.util.Locale.US, r.km), (r.end - r.start) / 60_000)
}
