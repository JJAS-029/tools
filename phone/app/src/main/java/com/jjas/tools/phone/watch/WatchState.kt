package com.jjas.tools.phone.watch

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import androidx.core.app.NotificationCompat
import com.jjas.tools.phone.rides.PhoneRide
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * What the Bip Max tells the phone (POST to 127.0.0.1:4790): your saved places (Lugares: bike,
 * keys…), shown here on a map; and the e-bike battery, so a new ride can warn you to charge it
 * without opening Bici on the watch (the notification reaches the watch through Zepp).
 */
object WatchState {
    private const val TAG = "WatchState"
    private const val PREFS = "watch"
    private const val CHANNEL = "avisos"
    const val WARN_PCT = 25

    data class Place(val id: String, val name: String, val lat: Double, val lon: Double, val ts: Long)

    private val _places = MutableStateFlow<List<Place>>(emptyList())
    val places: StateFlow<List<Place>> = _places

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(ctx: Context) { _places.value = parsePlaces(prefs(ctx).getString("places", "") ?: "") }

    private fun parsePlaces(json: String): List<Place> = runCatching {
        val a = JSONObject(json).optJSONArray("places") ?: return emptyList()
        (0 until a.length()).mapNotNull { i ->
            val o = a.getJSONObject(i)
            if (!o.has("lat") || !o.has("lon")) null
            else Place(o.optString("id"), o.optString("name"), o.getDouble("lat"), o.getDouble("lon"), o.optLong("ts"))
        }
    }.getOrDefault(emptyList())

    fun savePlaces(ctx: Context, body: String): String {
        val src = runCatching { JSONObject(body).optJSONArray("places") }.getOrNull() ?: return """{"ok":false}"""
        // Keep only sane entries: short name, real coordinates (the map shows these)
        val clean = org.json.JSONArray()
        for (i in 0 until minOf(src.length(), 20)) {
            val o = src.optJSONObject(i) ?: continue
            val lat = o.optDouble("lat", Double.NaN); val lon = o.optDouble("lon", Double.NaN)
            val c = JSONObject(o.toString())
            c.put("name", o.optString("name").replace(Regex("[<>&\"']"), "").take(30)) // shown in the map
            if (o.has("lat") && !(lat in -90.0..90.0 && lon in -180.0..180.0)) { c.remove("lat"); c.remove("lon") }
            clean.put(c)
        }
        val body = JSONObject().put("places", clean).toString()
        prefs(ctx).edit().putString("places", body).apply()
        _places.value = parsePlaces(body)
        return """{"ok":true}"""
    }

    /** {rangeKm, chargeTs, usedKm, ts, seen:[ride ids already counted on the watch]} */
    fun saveBike(ctx: Context, body: String): String {
        if (runCatching { JSONObject(body) }.isFailure) return """{"ok":false}"""
        prefs(ctx).edit().putString("bike", body).apply()
        return """{"ok":true}"""
    }

    /**
     * After new rides: km left = what the watch said + rides it hasn't counted yet. If that crosses
     * 25 %, one notification per charge («Carga la bici»).
     */
    /** (km left, %) of the bike with the rides the watch hasn't counted yet; null if unknown. */
    fun bikeLeft(ctx: Context, rides: List<PhoneRide> = com.jjas.tools.phone.rides.ridesFromJson(
        ctx.getSharedPreferences("rides", Context.MODE_PRIVATE).getString("known", "") ?: "")): Pair<Int, Int>? = runCatching {
        val b = JSONObject(prefs(ctx).getString("bike", "") ?: return null)
        val range = b.optDouble("rangeKm", 0.0)
        if (range <= 0 || b.optLong("chargeTs") <= 0) return null
        val seen = b.optJSONArray("seen")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
        // Rides the watch hasn't counted (not in «seen»), after the charge and after imports were turned on
        val from = maxOf(b.optLong("chargeTs"), b.optLong("importFrom"))
        val extra = rides.filter { it.id !in seen && it.end > from && it.km >= 0.2 }.sumOf { it.km }
        val left = range - b.optDouble("usedKm", 0.0) - extra
        left.toInt().coerceAtLeast(0) to (left / range * 100).toInt().coerceIn(0, 100)
    }.getOrNull()

    fun checkBike(ctx: Context, rides: List<PhoneRide>) = runCatching {
        val chargeTs = JSONObject(prefs(ctx).getString("bike", "") ?: return@runCatching).optLong("chargeTs")
        val (leftKm, pct) = bikeLeft(ctx, rides) ?: return@runCatching
        val left = leftKm.toDouble()
        val p = prefs(ctx)
        if (pct <= WARN_PCT && p.getLong("warnedFor", 0) != chargeTs &&
            notify(ctx, "Carga la bici", "Le quedan ~${left.toInt().coerceAtLeast(0)} km ($pct %)")) {
            p.edit().putLong("warnedFor", chargeTs).apply() // only once it really went out
        }
    }.onFailure { Log.w(TAG, "bike: ${it.message}") }

    /** True if it was shown (permission given). */
    private fun notify(ctx: Context, title: String, text: String): Boolean {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return false
        if (!nm.areNotificationsEnabled()) return false
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Avisos de Al Día", NotificationManager.IMPORTANCE_DEFAULT))
        val open = android.app.PendingIntent.getActivity(ctx, 0,
            android.content.Intent(ctx, com.jjas.tools.phone.MainActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE)
        return runCatching {
            nm.notify(title.hashCode(), NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(com.jjas.tools.phone.R.mipmap.ic_launcher).setContentTitle(title).setContentText(text)
                .setContentIntent(open).setAutoCancel(true).build())
        }.isSuccess
    }
}
