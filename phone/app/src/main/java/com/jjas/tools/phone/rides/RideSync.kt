package com.jjas.tools.phone.rides

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Bike rides from Health Connect → the watch. Samsung Health measures the ride with
 * GPS and shares it with Health Connect; we read the sessions of type biking and
 * their distance and send them over the Data Layer. Only reads, never writes.
 */
object RideSync {
    private const val TAG = "RideSync"
    private const val PREFS = "rides"

    data class Ui(val status: String = "", val rides: List<PhoneRide> = emptyList(), val hasAccess: Boolean = false)

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui

    val permissions: Set<String> = setOf(
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
    )

    /** Also asked when available: read with the app closed (the hourly sync, the watch's request). */
    const val BACKGROUND = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND

    fun available(ctx: Context) = HealthConnectClient.getSdkStatus(ctx) == HealthConnectClient.SDK_AVAILABLE

    fun client(ctx: Context) = HealthConnectClient.getOrCreate(ctx)

    fun backgroundSupported(ctx: Context): Boolean = available(ctx) &&
        client(ctx).features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) ==
        HealthConnectFeatures.FEATURE_STATUS_AVAILABLE

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Rides from the day sync was turned on (the older ones were already counted by hand). */
    private fun since(ctx: Context): Long {
        val p = prefs(ctx)
        if (!p.contains("since")) {
            val midnight = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            p.edit().putLong("since", midnight).apply()
        }
        return p.getLong("since", 0)
    }

    fun load(ctx: Context) {
        val known = ridesFromJson(prefs(ctx).getString("known", "") ?: "")
        _ui.value = _ui.value.copy(rides = known.reversed())
    }

    suspend fun refreshAccess(ctx: Context) {
        val ok = available(ctx) && client(ctx).permissionController.getGrantedPermissions().containsAll(permissions)
        _ui.value = _ui.value.copy(hasAccess = ok, status = when {
            !available(ctx) -> "Health Connect no está disponible en este teléfono"
            !ok -> "Falta el permiso de Health Connect"
            else -> _ui.value.status
        })
    }

    /**
     * Reads the recent bike rides and, only if something is new or changed, saves them and
     * sends them to the watch. Returns how many were new/changed (battery audit, phone #1).
     */
    suspend fun sync(ctx: Context, urgent: Boolean = false): Int = withContext(Dispatchers.IO) {
        if (!available(ctx)) return@withContext 0
        val hc = client(ctx)
        if (!hc.permissionController.getGrantedPermissions().containsAll(permissions)) {
            _ui.value = _ui.value.copy(hasAccess = false, status = "Falta el permiso de Health Connect")
            return@withContext 0
        }
        // Only the last 2 days (Samsung Health may share a ride late, never days later): reads stay small.
        val from = Instant.ofEpochMilli(maxOf(since(ctx), System.currentTimeMillis() - 2 * 86_400_000L))
        val sessions = hc.readRecords(ReadRecordsRequest(ExerciseSessionRecord::class, TimeRangeFilter.after(from))).records
            .filter { it.exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_BIKING }
        val fresh = sessions.map { s ->
            // Only the distance of the app that recorded the ride (no double counting with other sources).
            val agg = hc.aggregate(AggregateRequest(setOf(DistanceRecord.DISTANCE_TOTAL),
                TimeRangeFilter.between(s.startTime, s.endTime), setOf(s.metadata.dataOrigin)))
            val km = (agg[DistanceRecord.DISTANCE_TOTAL]?.inKilometers) ?: 0.0
            PhoneRide(s.metadata.id, s.startTime.toEpochMilli(), s.endTime.toEpochMilli(), km, s.metadata.dataOrigin.packageName)
        }
        val before = ridesFromJson(prefs(ctx).getString("known", "") ?: "")
        val known = mergeRides(before, fresh)
        val changed = changedRides(before, fresh)
        if (changed > 0) {
            prefs(ctx).edit().putString("known", ridesToJson(known)).apply()
            sendToWatch(ctx, known, urgent)
            // Found it: the other retries the watch asked for aren't needed.
            WorkManager.getInstance(ctx).let { wm -> RETRIES.forEach { wm.cancelUniqueWork("rides-$it") } }
        }
        schedule(ctx) // there is access: keep the periodic check (KEEP: doesn't restart it)
        _ui.value = _ui.value.copy(hasAccess = true, rides = known.reversed(),
            status = if (changed == 0) "Sin rodadas nuevas" else "$changed rodada(s) enviadas al reloj")
        Log.i(TAG, "${fresh.size} bike sessions, $changed new/changed, ${known.size} known")
        changed
    }

    /** A data item: the watch gets it even if it's connected later. Urgent only when the watch asked. */
    private fun sendToWatch(ctx: Context, rides: List<PhoneRide>, urgent: Boolean) {
        val req = PutDataMapRequest.create(RIDES_PATH).apply {
            dataMap.putString("json", ridesToJson(rides))
        }.asPutDataRequest().let { if (urgent) it.setUrgent() else it }
        runCatching { Tasks.await(Wearable.getDataClient(ctx).putDataItem(req), 20, TimeUnit.SECONDS) }
            .onFailure { Log.w(TAG, "data layer: ${it.message}") }
    }

    /**
     * Every hour with battery not low (it also wakes the local server for the Amazfit): the normal path is the watch asking when a
     * ride ends ([soon]). Scheduled only once there's Health Connect access.
     */
    fun schedule(ctx: Context) {
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("rides", ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<RideWorker>(1, TimeUnit.HOURS)
                .setConstraints(androidx.work.Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build())
    }

    private val RETRIES = listOf(2L, 10L, 30L)

    /** The watch saw a ride end: Samsung Health may take a few minutes to share it, so retry. */
    fun soon(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        RETRIES.forEach { m ->
            wm.enqueueUniqueWork("rides-$m", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<RideWorker>().setInitialDelay(m, TimeUnit.MINUTES)
                    .setInputData(androidx.work.workDataOf("urgent" to true)).build())
        }
    }
}

class RideWorker(ctx: Context, params: androidx.work.WorkerParameters) : androidx.work.CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        com.jjas.tools.phone.metro.BalanceServer.start(applicationContext) // also there for the Amazfit while we're alive
        runCatching { RideSync.sync(applicationContext, urgent = inputData.getBoolean("urgent", false)) }
            .onFailure { Log.w("RideSync", "sync", it) }
        return Result.success()
    }
}

/** The watch says «a bike ride just ended»: read Health Connect soon. */
class RideAskService : com.google.android.gms.wearable.WearableListenerService() {
    override fun onMessageReceived(e: com.google.android.gms.wearable.MessageEvent) {
        if (e.path == ASK_PATH) RideSync.soon(this)
    }
}
