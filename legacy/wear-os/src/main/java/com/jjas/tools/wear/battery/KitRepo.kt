package com.jjas.tools.wear.battery

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import com.jjas.tools.wear.R
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Bici Kit state: service km per part and today's checklist (SharedPreferences). */
object KitRepo {
    private lateinit var prefs: SharedPreferences

    var parts by mutableStateOf(defaultParts())
        private set
    var checks by mutableStateOf<Set<Int>>(emptySet())
        private set

    private fun today() = LocalDate.now().toEpochDay()

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences("bikekit", Context.MODE_PRIVATE)
        prefs.getString("parts", null)?.let { s ->
            runCatching {
                val a = JSONArray(s)
                val saved = (0 until a.length()).map { a.getJSONObject(it) }.associateBy { it.optString("id") }
                // Defaults define names and intervals; only the last service km is saved.
                parts = defaultParts().map { p -> saved[p.id]?.let { p.copy(lastKm = it.optDouble("lastKm", 0.0)) } ?: p }
            }
        }
        val saved = prefs.getString("checks", "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }.toSet()
        checks = checksFor(today(), prefs.getLong("checksDay", -1), saved)
    }

    fun service(id: String, odoKm: Double) {
        parts = serviced(parts, id, odoKm)
        val a = JSONArray()
        parts.forEach { a.put(JSONObject().put("id", it.id).put("lastKm", it.lastKm)) }
        prefs.edit().putString("parts", a.toString()).apply()
    }

    fun toggleCheck(i: Int) {
        val base = checksFor(today(), prefs.getLong("checksDay", -1), checks)
        checks = if (i in base) base - i else base + i
        prefs.edit().putString("checks", checks.joinToString(",")).putLong("checksDay", today()).apply()
    }

    /** One notification when a part becomes due between two odometer readings. */
    fun warnIfDue(ctx: Context, before: Double, after: Double) {
        val due = newlyDue(parts, before, after)
        if (due.isEmpty()) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("bike_kit", "Bici Kit", NotificationManager.IMPORTANCE_DEFAULT))
        val n = NotificationCompat.Builder(ctx, "bike_kit")
            .setSmallIcon(R.drawable.ic_stat_bike)
            .setContentTitle("Bici Kit: toca mantenimiento")
            .setContentText(due.joinToString(" · ") { it.name })
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(62, n) }
    }
}
