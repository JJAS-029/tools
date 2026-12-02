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
import com.jjas.tools.wear.tiles.KoalaTile
import com.jjas.tools.wear.tiles.refreshTile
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
        day = d
        prefs.edit()
            .putLong("steps", d.steps).putLong("stepsDay", d.stepsDay)
            .putLong("asleepSince", d.sleep.asleepSince).putInt("nightMin", d.sleep.nightMin)
            .putLong("nightDay", d.sleep.nightDay).putBoolean("asleepNow", d.asleepNow)
            .putBoolean("sleepSupported", d.sleepSupported).putInt("stepGoal", d.stepGoal)
            .putInt("petBoost", d.petBoost).putLong("petTs", d.petTs)
            .apply()
        refreshTile(app, KoalaTile::class.java)
    }

    /** Today's steps (-1 if the last count is from another day). */
    fun stepsToday(): Long = if (day.stepsDay == today()) day.steps else -1

    /** Minutes slept last night (-1 if unknown or not from today's wake-up). */
    fun sleepLastNight(): Int = if (day.sleep.nightDay == today()) day.sleep.nightMin else -1

    // ---------- Written by the background service ----------
    fun onSteps(steps: Long, ts: Long) = save(day.copy(steps = steps, stepsDay = dayOf(ts)))

    fun onActivityState(asleep: Boolean, ts: Long) =
        save(day.copy(sleep = onSleepState(day.sleep, asleep, ts, ::dayOf), asleepNow = asleep))

    // ---------- From the screen ----------
    fun pet(now: Long) {
        val (b, ts) = pet(day.petBoost, day.petTs, now)
        save(day.copy(petBoost = b, petTs = ts))
    }

    fun setStepGoal(goal: Int) = save(day.copy(stepGoal = goal))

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
            Log.i(TAG, "capabilities: steps=$stepsOk sleep=$sleepOk")
            save(day.copy(sleepSupported = sleepOk))
            val config = PassiveListenerConfig.builder()
                .setDataTypes(if (stepsOk) setOf(DataType.STEPS_DAILY) else emptySet())
                .setShouldUserActivityInfoBeRequested(sleepOk)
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
