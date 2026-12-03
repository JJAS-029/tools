package com.jjas.tools.wear.koala

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.health.services.client.HealthServices
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.UserActivityState
import androidx.health.services.client.data.PassiveListenerConfig
import com.jjas.tools.wear.tiles.refreshKoala
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Your day as the watch measures it (Health Services, delivered even with the app
 * closed): today's steps and sleep. Saved on the watch only.
 */
object ActivityRepo {
    private const val TAG = "KoalaActivity"
    private lateinit var prefs: SharedPreferences
    private lateinit var app: Context

    data class Day(
        val steps: Long = -1,
        val stepsDay: Long = -1, // epoch day of that count
        val sleep: SleepTrack = SleepTrack(),
        val asleepNow: Boolean = false,
        val sleepSupported: Boolean = true,
        val stepGoal: Int = 8000,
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
            steps = p.getLong("steps", -1),
            stepsDay = p.getLong("stepsDay", -1),
            sleep = SleepTrack(p.getLong("asleepSince", 0), p.getInt("nightMin", -1), p.getLong("nightDay", -1)),
            asleepNow = p.getBoolean("asleepNow", false),
            sleepSupported = p.getBoolean("sleepSupported", true),
            stepGoal = p.getInt("stepGoal", 8000),
            petBoost = p.getInt("petBoost", 0),
            petTs = p.getLong("petTs", 0),
        )
    }

    private fun save(d: Day) {
        if (d == day) return // nothing changed: no write, no widget redraw
        day = d
        prefs.edit()
            .putLong("steps", d.steps).putLong("stepsDay", d.stepsDay)
            .putLong("asleepSince", d.sleep.asleepSince).putInt("nightMin", d.sleep.nightMin)
            .putLong("nightDay", d.sleep.nightDay).putBoolean("asleepNow", d.asleepNow)
            .putBoolean("sleepSupported", d.sleepSupported).putInt("stepGoal", d.stepGoal)
            .putInt("petBoost", d.petBoost).putLong("petTs", d.petTs)
            .apply()
        refreshKoala(app)
    }

    /** Today's steps (-1 if the last count is from another day). */
    fun stepsToday(): Long = if (day.stepsDay == today()) day.steps else -1

    /** Minutes slept last night (-1 if unknown or not from today's wake-up). */
    fun sleepLastNight(): Int = if (day.sleep.nightDay == today()) day.sleep.nightMin else -1

    // ---------- Written by the background service ----------
    /**
     * Today's steps from any source (hardware counter, Health Services). Same day: the
     * larger one wins, because Health Services reports 0 on Galaxy watches.
     */
    fun onSteps(steps: Long, ts: Long) {
        val d = dayOf(ts)
        if (d == day.stepsDay && steps <= day.steps) return
        save(day.copy(steps = steps, stepsDay = d))
    }

    // ---------- Rides tracked by another app (Samsung Health…) ----------
    /** Today's distance (passive DISTANCE_DAILY), the baseline for a ride another app tracks. */
    fun onDistance(meters: Double) { prefs.edit().putFloat("distToday", meters.toFloat()).apply() }

    /**
     * Another app started / stopped a cycling exercise. When it stops, the distance
     * walked by the watch meanwhile is the ride: it goes to Baterías.
     */
    fun onOtherAppBike(riding: Boolean, ctx: Context) {
        val dist = prefs.getFloat("distToday", -1f)
        val start = prefs.getFloat("rideStartM", -1f)
        val shadow = com.jjas.tools.wear.battery.ShadowRide
        if (riding) {
            if (start < 0) prefs.edit().putFloat("rideStartM", dist.coerceAtLeast(0f)).apply()
            // Health Services doesn't share the distance on Galaxy watches: follow the GPS ourselves.
            shadow.start(ctx)
            return
        }
        if (start < 0 && !shadow.active(ctx)) return
        prefs.edit().remove("rideStartM").apply()
        val gpsKm = shadow.stop(ctx)
        if (com.jjas.tools.wear.battery.Ride.live.active) return // our own «Rodada» logs itself
        val km = maxOf(gpsKm, if (start >= 0 && dist > 0) (dist - start) / 1000.0 else 0.0)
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

    fun setStepGoal(goal: Int) = save(day.copy(stepGoal = goal))

    /** Asks Health Services to deliver what it has batched (steps, distance) right now. */
    fun flush(ctx: Context) {
        val f = HealthServices.getClient(ctx).passiveMonitoringClient.flushAsync()
        f.addListener({
            runCatching { f.get() }.onFailure { Log.w(TAG, "flush failed", it) }.onSuccess { Log.i(TAG, "flushed") }
        }, ContextCompat.getMainExecutor(ctx))
    }

    /**
     * Subscribes to daily steps and the asleep/awake state. Needs the physical
     * activity permission. Safe to call repeatedly.
     */
    fun register(ctx: Context) {
        val client = HealthServices.getClient(ctx).passiveMonitoringClient
        val main = ContextCompat.getMainExecutor(ctx)
        val caps = client.getCapabilitiesAsync()
        caps.addListener({
            val c = runCatching { caps.get() }.getOrNull()
            val sleepOk = c?.supportedUserActivityStates?.contains(UserActivityState.USER_ACTIVITY_ASLEEP) ?: false
            val stepsOk = c?.supportedDataTypesPassiveMonitoring?.contains(DataType.STEPS_DAILY) ?: false
            val distOk = c?.supportedDataTypesPassiveMonitoring?.contains(DataType.DISTANCE_DAILY) ?: false
            Log.i(TAG, "capabilities: steps=$stepsOk sleep=$sleepOk distance=$distOk")
            save(day.copy(sleepSupported = sleepOk))
            val config = PassiveListenerConfig.builder()
                .setDataTypes(
                    setOfNotNull(DataType.STEPS_DAILY.takeIf { stepsOk }, DataType.DISTANCE_DAILY.takeIf { distOk })
                )
                // Asleep/awake for the Koala, and "exercising" to catch bike rides from other apps.
                .setShouldUserActivityInfoBeRequested(true)
                .build()
            val f = client.setPassiveListenerServiceAsync(PassiveService::class.java, config)
            f.addListener({
                runCatching { f.get() }
                    .onSuccess { Log.i(TAG, "passive listener registered"); flush(ctx) }
                    .onFailure { Log.w(TAG, "register failed", it) }
            }, main)
        }, main)
    }
}
