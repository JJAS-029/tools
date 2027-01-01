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

    fun load(ctx: Context) { _places.value = parsePlaces(prefs(ctx).getString("places", "") ?: ""); _bike.value = bikeNow(ctx) }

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

    /** {rangeKm, chargeTs, usedKm, ts, seen:[ride ids already counted on the watch], editId} */
    fun saveBike(ctx: Context, body: String): String {
        val o = runCatching { JSONObject(body) }.getOrNull() ?: return """{"ok":false}"""
        val p = prefs(ctx)
        val edit = p.getString("bikeEdit", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (edit != null) {
            // The watch hasn't applied the phone's change yet: keep showing the change, not its old numbers
            if (o.optLong("editId") != edit.optLong("id")) return """{"ok":true}"""
            p.edit().remove("bikeEdit").apply()
        }
        p.edit().putString("bike", body).apply()
        _bike.value = bikeNow(ctx)
        return """{"ok":true}"""
    }

    /** The change made on the phone that the watch still has to apply (sent with /rodadas), or null. */
    fun bikeEdit(ctx: Context): String? = prefs(ctx).getString("bikeEdit", null)

    /**
     * Change the bike from the phone: charged now, total range and/or km left. It shows here at once and
     * goes to the watch the next time Bici opens there (the watch answers with editId and it's done).
     */
    fun editBike(ctx: Context, charged: Boolean, rangeKm: Int?, leftKm: Double?) {
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        val old = runCatching { JSONObject(p.getString("bike", "") ?: "") }.getOrElse { JSONObject() }
        val prev = runCatching { JSONObject(p.getString("bikeEdit", "") ?: "") }.getOrNull()
        val e = JSONObject().put("id", now)
        // A second change before the watch took the first one keeps the first one's «charged»
        val chargeTs = when { charged -> now; prev?.has("chargeTs") == true -> prev.getLong("chargeTs"); else -> null }
        chargeTs?.let { e.put("chargeTs", it) }
        (rangeKm ?: prev?.optInt("rangeKm")?.takeIf { it > 0 })?.let { e.put("rangeKm", it) }
        leftKm?.let { e.put("leftKm", Math.round(it * 10) / 10.0) }
        p.edit().putString("bikeEdit", e.toString()).apply()
        // What the phone shows meanwhile
        val range = e.optInt("rangeKm").takeIf { it > 0 } ?: old.optInt("rangeKm", 50)
        val used = when {
            leftKm != null -> (range - leftKm).coerceAtLeast(0.0)
            charged -> 0.0
            else -> old.optDouble("usedKm", 0.0)
        }
        old.put("rangeKm", range).put("usedKm", used).put("ts", now)
        if (chargeTs != null) old.put("chargeTs", chargeTs).put("importFrom", maxOf(old.optLong("importFrom"), chargeTs))
        if (leftKm != null) old.put("importFrom", maxOf(old.optLong("importFrom"), now))   // rides before this are already in «km left»
        p.edit().putString("bike", old.toString()).apply()
        _bike.value = bikeNow(ctx)
    }

    data class BikeNow(val leftKm: Int, val pct: Int, val rangeKm: Int, val chargeTs: Long, val syncTs: Long, val pending: Boolean)

    private val _bike = MutableStateFlow<BikeNow?>(null)
    val bike: StateFlow<BikeNow?> = _bike

    fun refreshBike(ctx: Context) { _bike.value = bikeNow(ctx) }

    private fun bikeNow(ctx: Context): BikeNow? = runCatching {
        val b = JSONObject(prefs(ctx).getString("bike", "") ?: return null)
        val (left, pct) = bikeLeft(ctx) ?: return null
        BikeNow(left, pct, b.optDouble("rangeKm").toInt(), b.optLong("chargeTs"), b.optLong("ts"), prefs(ctx).contains("bikeEdit"))
    }.getOrNull()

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
