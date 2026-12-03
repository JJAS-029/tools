package com.jjas.tools.wear.koala

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.health.services.client.HealthServices
import androidx.health.services.client.data.PassiveListenerConfig
import androidx.health.services.client.data.UserActivityState
import com.jjas.tools.wear.tiles.refreshKoala
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Your day as the watch already knows it, at no extra cost: Health Services tells us
 * when you fall asleep, wake up or exercise (no steps: on Galaxy watches they come as
 * 0, and counting them ourselves needed alarms). Saved on the watch only.
 */
object ActivityRepo {
    private const val TAG = "KoalaActivity"
    private lateinit var prefs: SharedPreferences
    private lateinit var app: Context

    data class Day(
        val sleep: SleepTrack = SleepTrack(),
        val asleepNow: Boolean = false,
        val sleepSupported: Boolean = true,
        val petBoost: Int = 0,
        val petTs: Long = 0,
    )

    var day by mutableStateOf(Day())
        private set

    fun dayOf(ts: Long): Long =
        Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

    fun today(): Long = LocalDate.now().toEpochDay()

    fun init(ctx: Context) {
        if (!::prefs.isInitialized) {
            app = ctx.applicationContext
            prefs = app.getSharedPreferences("activity", Context.MODE_PRIVATE)
        }
        reload()
    }

    /** Reloads what the background service saved. */
    fun reload() {
        val p = prefs
        day = Day(
            sleep = SleepTrack(p.getLong("asleepSince", 0), p.getInt("nightMin", -1), p.getLong("nightDay", -1)),
            asleepNow = p.getBoolean("asleepNow", false),
            sleepSupported = p.getBoolean("sleepSupported", true),
            petBoost = p.getInt("petBoost", 0),
            petTs = p.getLong("petTs", 0),
        )
    }

    private fun save(d: Day) {
        if (d == day) return // nothing changed: no write, no widget redraw
        day = d
        prefs.edit()
            .putLong("asleepSince", d.sleep.asleepSince).putInt("nightMin", d.sleep.nightMin)
            .putLong("nightDay", d.sleep.nightDay).putBoolean("asleepNow", d.asleepNow)
            .putBoolean("sleepSupported", d.sleepSupported)
            .putInt("petBoost", d.petBoost).putLong("petTs", d.petTs)
            .apply()
        refreshKoala(app)
    }

    /** Minutes slept last night (-1 if unknown or not from today's wake-up). */
    fun sleepLastNight(): Int = if (day.sleep.nightDay == today()) day.sleep.nightMin else -1

    // ---------- Written by the background service ----------
    /**
     * Another app (Samsung Health) started / stopped a cycling exercise. Health Services
     * doesn't share its distance on Galaxy watches, so [com.jjas.tools.wear.battery.ShadowRide]
     * follows the GPS in passive mode meanwhile; at the end the km go to Baterías.
     */
    fun onOtherAppBike(riding: Boolean, ctx: Context) {
        val shadow = com.jjas.tools.wear.battery.ShadowRide
        if (riding) { shadow.start(ctx); return }
        if (!shadow.active(ctx)) return
        val km = shadow.stop(ctx)
        if (com.jjas.tools.wear.battery.Ride.live.active) return // our own «Rodada» logs itself
        Log.i(TAG, "other app's bike ride: ${"%.2f".format(km)} km")
        if (km > 0) {
            com.jjas.tools.wear.battery.BattRepo.init(ctx)
            com.jjas.tools.wear.battery.BattRepo.logRide(ctx, km)
        }
    }

    fun onActivityState(asleep: Boolean, ts: Long) =
        save(day.copy(sleep = onSleepState(day.sleep, asleep, ts, ::dayOf), asleepNow = asleep))

    // ---------- From the screen ----------
    fun pet(now: Long) {
        val (b, ts) = pet(day.petBoost, day.petTs, now)
        save(day.copy(petBoost = b, petTs = ts))
    }

    /**
     * Subscribes to the asleep/awake/exercise state only (no data types: nothing to
     * batch or deliver periodically). Needs the physical activity permission. Safe to
     * call repeatedly.
     */
    fun register(ctx: Context) {
        val client = HealthServices.getClient(ctx).passiveMonitoringClient
        val main = ContextCompat.getMainExecutor(ctx)
        val caps = client.getCapabilitiesAsync()
        caps.addListener({
            val c = runCatching { caps.get() }.getOrNull()
            val sleepOk = c?.supportedUserActivityStates?.contains(UserActivityState.USER_ACTIVITY_ASLEEP) ?: false
            Log.i(TAG, "capabilities: sleep=$sleepOk")
            save(day.copy(sleepSupported = sleepOk))
            val config = PassiveListenerConfig.builder()
                .setDataTypes(emptySet())
                // Asleep/awake for the Koala, and "exercising" to catch bike rides from other apps.
                .setShouldUserActivityInfoBeRequested(true)
                .build()
            val f = client.setPassiveListenerServiceAsync(PassiveService::class.java, config)
            f.addListener({
                runCatching { f.get() }
                    .onSuccess { Log.i(TAG, "passive listener registered") }
                    .onFailure { Log.w(TAG, "register failed", it) }
            }, main)
        }, main)
    }
}
