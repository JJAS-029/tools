package com.jjas.tools.wear.koala

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Intent
import android.os.SystemClock
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Today's steps from the watch's hardware counter (TYPE_STEP_COUNTER). On Galaxy
 * watches Health Services gives other apps 0 steps, so the Koala reads them here.
 * Read when the app opens, on Health Services callbacks and every ~15 min (inexact alarm).
 */
object StepCounter {
    private const val TAG = "KoalaActivity"

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("steps", Context.MODE_PRIVATE)

    private fun load(ctx: Context) = prefs(ctx).let {
        StepTrack(it.getLong("day", -1), it.getLong("today", 0), it.getLong("last", -1))
    }

    private fun save(ctx: Context, t: StepTrack) = prefs(ctx).edit()
        .putLong("day", t.day).putLong("today", t.today).putLong("last", t.last).apply()

    fun allowed(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    /** One reading of the counter (null if there's no sensor, no permission or it doesn't answer). */
    private suspend fun readCounter(ctx: Context, waitMs: Long = 3_000): Long? {
        if (!allowed(ctx)) return null
        val sm = ctx.getSystemService(SensorManager::class.java) ?: return null
        val sensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return null
        return withTimeoutOrNull(waitMs) {
            suspendCancellableCoroutine { cont ->
                val l = object : SensorEventListener {
                    override fun onSensorChanged(e: SensorEvent) {
                        sm.unregisterListener(this)
                        if (cont.isActive) cont.resume(e.values[0].toLong())
                    }
                    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
                }
                sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_NORMAL)
                cont.invokeOnCancellation { sm.unregisterListener(l) }
            }
        }
    }

    /** Reads the counter and gives today's steps to the Koala. */
    suspend fun update(ctx: Context) {
        val c = readCounter(ctx) ?: return
        val now = System.currentTimeMillis()
        val bootDay = ActivityRepo.dayOf(now - SystemClock.elapsedRealtime())
        val old = load(ctx)
        val t = onCounter(old, c, ActivityRepo.dayOf(now), bootDay)
        if (t == old) return
        save(ctx, t)
        ActivityRepo.init(ctx)
        ActivityRepo.onSteps(t.today, now)
        Log.i(TAG, "step counter: $c → today ${t.today}")
    }

    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    /** Fire-and-forget reading (from services and callbacks). */
    fun updateAsync(ctx: Context, done: () -> Unit = {}) {
        val app = ctx.applicationContext
        scope.launch { try { update(app) } finally { done() } }
    }

    /**
     * About every hour, also with the app closed. Inexact and non-waking: Android runs it
     * with other wake-ups, so it costs almost nothing (the midnight split may be off a bit).
     */
    fun schedule(ctx: Context) {
        val pi = PendingIntent.getBroadcast(
            ctx, 9, Intent(ctx, StepAlarm::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // Not a wake-up alarm: it runs the next time the watch is awake anyway (rule D1).
        ctx.getSystemService(AlarmManager::class.java).setInexactRepeating(
            AlarmManager.ELAPSED_REALTIME,
            SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_HOUR,
            AlarmManager.INTERVAL_HOUR, pi,
        )
    }
}

/** The ~15 min alarm (and after a reboot): read the counter. */
class StepAlarm : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            StepCounter.schedule(ctx)
            com.jjas.tools.wear.battery.ShadowRide.reset(ctx)
        }
        val pending = goAsync()
        StepCounter.updateAsync(ctx) { pending.finish() }
    }
}
