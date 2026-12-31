package com.jjas.tools.wear.battery

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.health.services.client.ExerciseUpdateCallback
import androidx.health.services.client.HealthServices
import androidx.health.services.client.data.Availability
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.ExerciseConfig
import androidx.health.services.client.data.ExerciseLapSummary
import androidx.health.services.client.data.ExerciseState
import androidx.health.services.client.data.ExerciseType
import androidx.health.services.client.data.ExerciseUpdate
import com.jjas.tools.wear.MainActivity
import com.jjas.tools.wear.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch

/** What the ride screen shows (live). */
object Ride {
    data class Live(
        val active: Boolean = false,
        val startTs: Long = 0,
        val meters: Double = 0.0,
        val speedMs: Double = 0.0,
        val gps: Boolean = false,
        val activeMs: Long = 0,
    )

    var live by mutableStateOf(Live())
        internal set

    /** Last finished ride, to show "Registré 7.5 km" on the screen. */
    var lastKm by mutableStateOf(-1.0)
        internal set
}

/**
 * «Rodada»: a cycling exercise of Health Services (GPS distance and speed) that keeps
 * measuring with the screen off. When it ends, its real km go to Baterías (and cheer
 * the Koala up). Foreground service of type location.
 */
class RideService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val client by lazy { HealthServices.getClient(this).exerciseClient }
    private var ended = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        BattRepo.init(this)
        when (intent?.action) {
            ACTION_STOP -> scope.launch { stop() }
            else -> if (!Ride.live.active) start()
        }
        return START_NOT_STICKY
    }

    private fun start() {
        channel(this)
        ServiceCompat.startForeground(this, NOTIF_ID, notif("Empezando…"),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        Ride.live = Ride.Live(active = true, startTs = System.currentTimeMillis())
        Ride.lastKm = -1.0
        ended = false
        client.setUpdateCallback(callback)
        scope.launch {
            runCatching {
                val caps = client.getCapabilitiesAsync().await()
                val supported = caps.getExerciseTypeCapabilities(ExerciseType.BIKING).supportedDataTypes
                val types = setOf(DataType.DISTANCE_TOTAL, DataType.SPEED).filter { it in supported }.toSet()
                val config = ExerciseConfig.builder(ExerciseType.BIKING)
                    .setDataTypes(types)
                    .setIsAutoPauseAndResumeEnabled(false)
                    .setIsGpsEnabled(true)
                    .build()
                client.startExerciseAsync(config).await()
                Log.i(TAG, "ride started with $types")
                watchdog()
            }.onFailure {
                Log.w(TAG, "could not start the ride", it)
                Ride.live = Ride.Live()
                runCatching { client.clearUpdateCallbackAsync(callback) }
                stopSelf()
            }
        }
    }

    /**
     * Forgot to tap «Terminar»? The ride ends by itself after [IDLE_END_MS] without
     * moving, or after [MAX_RIDE_MS] in any case (rule D2: no endless GPS).
     */
    private fun watchdog() = scope.launch {
        var anchor = 0.0 // distance at the last real movement
        var movedAt = System.currentTimeMillis()
        while (Ride.live.active && !ended) {
            delay(CHECK_MS)
            val l = Ride.live
            val now = System.currentTimeMillis()
            // Moving = 20 m more than at the last movement (slow climbs add up over minutes).
            if (l.meters - anchor >= 20.0) { anchor = l.meters; movedAt = now }
            val tooLong = now - l.startTs > MAX_RIDE_MS
            if (now - movedAt >= IDLE_END_MS || tooLong) {
                Log.i(TAG, if (tooLong) "ride: max time, ending" else "ride: not moving, ending")
                stop()
                break
            }
        }
    }

    private suspend fun stop() {
        runCatching { client.endExerciseAsync().await() }
        // The ENDED update normally finishes it; if it doesn't come within 10 s, close anyway.
        delay(10_000)
        finish()
    }

    /** Logs the km once (from the last update) and closes. */
    private fun finish() {
        if (ended) return
        ended = true
        val km = Ride.live.meters / 1000.0
        Ride.lastKm = km
        BattRepo.logRide(this, km)
        Ride.live = Ride.Live()
        runCatching { client.clearUpdateCallbackAsync(callback) }
        stopSelf()
    }

    private val callback = object : ExerciseUpdateCallback {
        override fun onExerciseUpdateReceived(update: ExerciseUpdate) {
            val m = update.latestMetrics
            val dist = m.getData(DataType.DISTANCE_TOTAL)?.total
            val speed = m.getData(DataType.SPEED).lastOrNull()?.value
            val active = update.activeDurationCheckpoint?.activeDuration?.toMillis() ?: Ride.live.activeMs
            Ride.live = Ride.live.copy(
                meters = dist ?: Ride.live.meters,
                speedMs = speed ?: Ride.live.speedMs,
                activeMs = active,
            )
            updateNotif()
            if (update.exerciseStateInfo.state.isEnded) finish()
        }

        override fun onAvailabilityChanged(dataType: DataType<*, *>, availability: Availability) {
            if (dataType == DataType.LOCATION || dataType == DataType.SPEED) {
                Ride.live = Ride.live.copy(gps = availability.toString().contains("ACQUIRED"))
            }
        }

        override fun onLapSummaryReceived(lapSummary: ExerciseLapSummary) {}
        override fun onRegistered() {}
        override fun onRegistrationFailed(throwable: Throwable) {
            Log.w(TAG, "callback registration failed", throwable)
        }
    }

    private var lastText = ""

    private fun updateNotif() {
        val l = Ride.live
        val text = "${fmtKm(l.meters / 1000)} km · ${"%.0f".format(l.speedMs * 3.6)} km/h"
        if (text == lastText) return
        lastText = text
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notif(text))
    }

    private fun notif(text: String) = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_stat_bike)
        .setContentTitle("Rodada")
        .setContentText(text)
        .setOngoing(true)
        .setSilent(true)
        .setContentIntent(
            PendingIntent.getActivity(this, 7, Intent(this, MainActivity::class.java).putExtra("route", "ride"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        )
        .build()

    override fun onDestroy() {
        if (!ended) {
            // Stopped from outside mid-ride: don't leave a GPS exercise open in Health Services,
            // and don't leave the screen (and a new start) believing a ride is running.
            Ride.live = Ride.Live()
            runCatching { client.endExerciseAsync() }
            runCatching { client.clearUpdateCallbackAsync(callback) }
        }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "Ride"
        private const val CHANNEL = "ride"
        private const val NOTIF_ID = 51
        private const val CHECK_MS = 60_000L
        private const val IDLE_END_MS = 30 * 60_000L // 30 min without moving
        private const val MAX_RIDE_MS = 6 * 3_600_000L // 6 h at most

        fun start(ctx: Context) =
            ContextCompat.startForegroundService(ctx, Intent(ctx, RideService::class.java))

        fun stop(ctx: Context) =
            ctx.startService(Intent(ctx, RideService::class.java).setAction(ACTION_STOP))

        private const val ACTION_STOP = "stop"

        fun channel(ctx: Context) {
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Rodada en bici", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }
}
