package com.jjas.tools.wear.battery

import android.content.Context
import android.content.SharedPreferences
import android.os.BatteryManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jjas.tools.wear.tiles.refreshBike
import org.json.JSONArray
import org.json.JSONObject

/** Bike/watch battery state, saved on the watch (SharedPreferences as JSON). */
object BattRepo {
    private lateinit var prefs: SharedPreferences
    private lateinit var app: Context

    var bike by mutableStateOf(Bike())
        private set
    var watch by mutableStateOf(WatchBat())
        private set

    /** What the km editor is changing: a use (0..2) or the range (-1). */
    var editIdx by mutableStateOf(0)

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        app = ctx.applicationContext
        prefs = app.getSharedPreferences("battery", Context.MODE_PRIVATE)
        prefs.getString("bike", null)?.let { runCatching { bike = bikeFromJson(JSONObject(it)) } }
        prefs.getString("watch", null)?.let { runCatching { watch = watchFromJson(JSONObject(it)) } }
    }

    fun updateBike(f: (Bike) -> Bike) {
        val next = f(bike)
        if (next == bike) return
        val odoBefore = bikeOdo(bike)
        bike = next
        // Bici Kit: warn once when a part reaches its service km (rides and manual trips).
        KitRepo.init(app)
        KitRepo.warnIfDue(app, odoBefore, bikeOdo(next))
        prefs.edit().putString("bike", bikeToJson(bike).toString()).apply()
        refreshBike(app) // the bike widget, and the Koala (trips cheer it up)
    }

    /**
     * A ride measured by the watch (own «Rodada» or one detected from another app):
     * logs its km and warns once when the bike drops to 25 %.
     */
    fun logRide(ctx: Context, km: Double, ts: Long = System.currentTimeMillis()) {
        val now = System.currentTimeMillis()
        val before = bike
        val next = bikeAddKm(before, km, ts)
        if (next == before) return // too short: nothing to save or redraw
        updateBike { next }
        android.util.Log.i("Ride", "logged ${fmtKm(km)} km")
        if (bikeNeedsCharge(before, bike, now)) chargeReminder(ctx, bikeState(bike, now))
    }

    /**
     * Rides the phone read from Health Connect: each one is logged once, with its real km
     * and its own time, and a short notice says so. Returns how many were new.
     */
    @Synchronized
    fun logPhoneRides(ctx: Context, json: String): Int {
        val rides = parsePhoneRides(json)
        val seen = prefs.getStringSet("phoneSeen", emptySet())!!
        val fresh = newPhoneRides(rides, seen, bike.chargeTs)
        fresh.forEach { logRide(ctx, it.km, it.end) }
        // Remember every id it got (also the skipped ones) so nothing is counted twice; keep the list short.
        prefs.edit().putStringSet("phoneSeen", (seen + rides.map { it.id }).toList().takeLast(100).toSet()).apply()
        if (fresh.isNotEmpty()) rideNotice(ctx, fresh)
        return fresh.size
    }

    private fun rideNotice(ctx: Context, rides: List<PhoneRide>) {
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(
            android.app.NotificationChannel("bike_rides", "Rodadas registradas", android.app.NotificationManager.IMPORTANCE_LOW)
        )
        val s = bikeState(bike, System.currentTimeMillis())
        val km = rides.joinToString(" + ") { fmtKm(it.km) }
        val n = androidx.core.app.NotificationCompat.Builder(ctx, "bike_rides")
            .setSmallIcon(com.jjas.tools.wear.R.drawable.ic_stat_bike)
            .setContentTitle("Rodada registrada: $km km")
            .setContentText("De Samsung Health · bici al ${s.pct}%")
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(63, n) }
    }

    private fun chargeReminder(ctx: Context, s: BikeState) {
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(
            android.app.NotificationChannel("bike_charge", "Cargar la bici", android.app.NotificationManager.IMPORTANCE_HIGH)
        )
        val n = androidx.core.app.NotificationCompat.Builder(ctx, "bike_charge")
            .setSmallIcon(com.jjas.tools.wear.R.drawable.ic_stat_bike)
            .setContentTitle("Carga la bici")
            .setContentText("Le queda ${s.pct}% · ${fmtKm(s.remaining)} km")
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(61, n) }
    }

    fun updateWatch(f: (WatchBat) -> WatchBat) {
        watch = f(watch)
        prefs.edit().putString("watch", watchToJson(watch).toString()).apply()
    }

    /** Current level (0-100) and whether it's charging. */
    fun readBattery(ctx: Context): Pair<Int, Boolean> {
        val bm = ctx.getSystemService(BatteryManager::class.java)
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) to bm.isCharging
    }

    // ---------- JSON ----------
    private fun bikeToJson(b: Bike) = JSONObject().apply {
        put("rangeKm", b.rangeKm)
        put("chargeTs", b.chargeTs)
        put("avgDaily", b.avgDaily)
        put("totalTrips", b.totalTrips)
        put("odoKm", b.odoKm)
        put("trips", JSONArray().apply {
            b.trips.forEach { put(JSONObject().put("km", it.km).put("ts", it.ts)) }
        })
        put("uses", JSONArray().apply {
            b.uses.forEach { put(JSONObject().put("n", it.n).put("km", it.km)) }
        })
    }

    private fun bikeFromJson(o: JSONObject): Bike {
        val d = Bike()
        val trips = o.optJSONArray("trips")?.let { a ->
            List(a.length()) { a.getJSONObject(it).let { t -> Trip(t.getDouble("km"), t.getLong("ts")) } }
        } ?: d.trips
        val uses = o.optJSONArray("uses")?.let { a ->
            migrateUses(List(a.length()) { a.getJSONObject(it).let { u -> Use(u.getString("n"), u.getDouble("km")) } })
        } ?: d.uses
        return Bike(
            rangeKm = o.optInt("rangeKm", d.rangeKm),
            chargeTs = o.optLong("chargeTs", 0),
            trips = trips,
            uses = uses,
            avgDaily = o.optDouble("avgDaily", 0.0),
            totalTrips = o.optInt("totalTrips", 0),
            odoKm = o.optDouble("odoKm", -1.0),
        )
    }

    private fun watchToJson(w: WatchBat) = JSONObject()
        .put("chargeTs", w.chargeTs).put("chargeLevel", w.chargeLevel).put("rate", w.rate)

    private fun watchFromJson(o: JSONObject) = WatchBat(
        chargeTs = o.optLong("chargeTs", 0),
        chargeLevel = o.optInt("chargeLevel", 100),
        rate = o.optDouble("rate", 0.0),
    )
}
