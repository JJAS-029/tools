package com.jjas.tools.wear.desk

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.jjas.tools.wear.MainActivity
import com.jjas.tools.wear.R
import com.jjas.tools.wear.tiles.refreshAgents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Avisarme": watches the PC while you are away from it and buzzes when an
 * agent finishes or Claude needs your permission. Checks often only while an
 * agent works; stops by itself after [IDLE_STOP_MS] with nobody working.
 */
class DeskService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var loopJob: kotlinx.coroutines.Job? = null
    private var askNotif: Int? = null // the "Claude pide…" notification on screen

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        DeskRepo.init(this)
        channels(this)
        ServiceCompat.startForeground(
            this, ONGOING_ID, ongoing("Vigilando a tus agentes"),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
        // (Re)start the loop if it isn't running, e.g. «Avisarme» toggled off and on quickly.
        if (loopJob?.isActive != true) {
            acquireWifi()
            loopJob = scope.launch { try { loop() } finally { dropWifi() } }
        }
        return START_STICKY
    }

    private suspend fun loop() {
        var prev: Desk? = null
        var track = Track()
        var lastBusy = System.currentTimeMillis()
        var fails = 0
        var lastWho: String? = null
        var lastNeeds: String? = null
        var liveFailedAt = 0L
        val startedAt = System.currentTimeMillis()
        var offlineSince = 0L

        /** One reading (polled or pushed): alerts, widgets and the ongoing notification. */
        fun handle(cur: Desk) {
            fails = 0
            val (events, t) = deskEvents(prev, cur, track)
            track = t
            // Compare with the previous reading BEFORE replacing it.
            val changed = prev == null || cur.who != lastWho || cur.needs != lastNeeds ||
                cur.permission != prev?.permission
            prev = cur
            events.forEach { alert(it) }
            // Answered on the PC (or it expired): take the buttons off the watch.
            if (cur.permission == null) askNotif?.let {
                getSystemService(NotificationManager::class.java).cancel(it)
                askNotif = null
            }
            if (changed) refreshAgents(this)
            lastWho = cur.who
            lastNeeds = cur.needs
            if (cur.working || cur.job?.busy == true) lastBusy = System.currentTimeMillis()
            updateOngoing(cur)
        }

        while (DeskRepo.alerts) {
            // The 6 h cap applies whatever path we take (also right after the live channel).
            if (System.currentTimeMillis() - startedAt > MAX_RUN_MS) {
                Log.i("Desk", "max run time: stopping")
                DeskRepo.saveAlerts(false)
                break
            }
            val cur = DeskRepo.fetch()
            if (cur != null) handle(cur) else { fails++; updateOngoing(null) }

            // Someone works: instead of asking every few seconds, listen to the PC's live
            // channel; it pushes only changes. Leave it ~90 s after the work stops.
            val busy = cur != null && (cur.working || cur.job?.busy == true)
            if (busy && System.currentTimeMillis() - liveFailedAt > LIVE_RETRY_MS) {
                val t0 = System.currentTimeMillis()
                val connected = DeskRepo.stream { d ->
                    withContext(Dispatchers.Main) {
                        if (d != null) handle(d)
                        // Heartbeat while someone still works (no change to push): still busy.
                        else if (prev?.working == true || prev?.job?.busy == true) lastBusy = System.currentTimeMillis()
                    }
                    val t = System.currentTimeMillis()
                    DeskRepo.alerts && t - lastBusy < LIVE_LINGER_MS && t - startedAt < MAX_RUN_MS
                }
                // Couldn't connect, or it dropped right away: poll for a while instead of retrying in a loop.
                if (!connected || System.currentTimeMillis() - t0 < 15_000) liveFailedAt = System.currentTimeMillis()
                else continue // back to a normal reading, then decide again
            }
            val now = System.currentTimeMillis()
            if (cur == null && offlineSince == 0L) offlineSince = now
            if (cur != null) offlineSince = 0L
            val stuck = now - startedAt > MAX_RUN_MS // an agent "working" forever
            val gone = offlineSince > 0 && now - offlineSince > OFFLINE_STOP_MS // away from the PC
            if (stuck || gone) {
                Log.i("Desk", if (stuck) "max run time: stopping" else "PC unreachable for long: stopping")
                DeskRepo.saveAlerts(false)
                break
            }
            if (now - lastBusy > IDLE_STOP_MS) {
                Log.i("Desk", "nobody working for a while: stopping")
                DeskRepo.saveAlerts(false)
                break
            }
            val wait = when {
                // Answering needs a quick look: Claude waits 30 s at most.
                cur?.claude == true && DeskRepo.token.isNotEmpty() -> ASK_EVERY_MS
                cur?.job?.busy == true -> BUSY_EVERY_MS / 2 // your answer is on its way
                cur?.working == true -> BUSY_EVERY_MS
                fails >= 3 -> OFFLINE_EVERY_MS
                else -> IDLE_EVERY_MS
            }
            if (wait >= IDLE_EVERY_MS) {
                // Long pause: let the watch go back to Bluetooth meanwhile (rule R2). If the
                // service stops during the delay, the Wi-Fi is NOT taken again.
                dropWifi()
                delay(wait)
                acquireWifi()
            } else delay(wait)
        }
        stopSelf()
    }

    private fun updateOngoing(d: Desk?) {
        val text = when {
            d == null -> "Sin conexión con la PC"
            d.needs != null -> "Claude te necesita"
            d.who != null -> "${d.who} trabajando"
            else -> "Nadie trabaja ahora"
        }
        if (text == lastOngoing) return // same text: don't wake SystemUI for nothing
        lastOngoing = text
        getSystemService(NotificationManager::class.java).notify(ONGOING_ID, ongoing(text))
    }

    private var lastOngoing = ""

    private fun ongoing(text: String): Notification =
        NotificationCompat.Builder(this, CH_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_agent)
            .setContentTitle("Agentes")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openApp(this))
            .build()

    private fun alert(e: DeskEvent) {
        val (title, text) = eventText(e)
        val nid = alertId++
        val b = NotificationCompat.Builder(this, CH_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_agent)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp(this))
        if (e is DeskEvent.JobDone) b.setStyle(NotificationCompat.BigTextStyle().bigText(text))
        if (e is DeskEvent.Ask) {
            askNotif?.let { getSystemService(NotificationManager::class.java).cancel(it) }
            askNotif = nid
            b.setStyle(NotificationCompat.BigTextStyle().bigText(text))
            b.setTimeoutAfter(60_000) // the PC stops waiting after 30 s anyway
            b.addAction(answerAction(this, e.p.id, nid, true))
            b.addAction(answerAction(this, e.p.id, nid, false))
        }
        runCatching { getSystemService(NotificationManager::class.java).notify(nid, b.build()) }
    }

    override fun onDestroy() {
        scope.cancel()
        dropWifi()
        super.onDestroy()
    }

    // Our own share of the Wi-Fi: taken and given back exactly once (no leak if we stop mid-pause).
    private var wifiHeld = false

    private fun acquireWifi() {
        if (!wifiHeld) { wifiHeld = true; DeskRepo.holdWifi() }
    }

    private fun dropWifi() {
        if (wifiHeld) { wifiHeld = false; DeskRepo.releaseWifi() }
    }

    companion object {
        private const val CH_ONGOING = "desk_ongoing"
        private const val CH_ALERTS = "desk_alerts"
        private const val ONGOING_ID = 41
        private var alertId = 100
        const val BUSY_EVERY_MS = 10_000L
        const val LIVE_LINGER_MS = 90_000L // stay on the live channel this long after work stops
        const val LIVE_RETRY_MS = 2 * 60_000L // live channel unavailable: poll, retry later
        const val MAX_RUN_MS = 6 * 3_600_000L
        const val OFFLINE_STOP_MS = 30 * 60_000L
        const val ASK_EVERY_MS = 3_000L

        private fun answerAction(ctx: Context, id: String, nid: Int, allow: Boolean) =
            NotificationCompat.Action.Builder(
                0, if (allow) "Permitir" else "Denegar",
                PendingIntent.getBroadcast(
                    ctx, nid * 2 + (if (allow) 1 else 0),
                    Intent(ctx, AnswerReceiver::class.java).setAction(AnswerReceiver.ACTION)
                        .putExtra(AnswerReceiver.EXTRA_ID, id)
                        .putExtra(AnswerReceiver.EXTRA_ALLOW, allow)
                        .putExtra(AnswerReceiver.EXTRA_NOTIF, nid),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            ).build()
        const val IDLE_EVERY_MS = 60_000L
        const val OFFLINE_EVERY_MS = 3 * 60_000L
        const val IDLE_STOP_MS = 2 * 3_600_000L

        fun start(ctx: Context) {
            DeskRepo.saveAlerts(true)
            ContextCompat.startForegroundService(ctx, Intent(ctx, DeskService::class.java))
        }

        fun stop(ctx: Context) {
            DeskRepo.saveAlerts(false)
            ctx.stopService(Intent(ctx, DeskService::class.java))
        }

        private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).putExtra("route", "agents"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun channels(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CH_ONGOING, "Vigilando agentes", NotificationManager.IMPORTANCE_LOW)
            )
            nm.createNotificationChannel(
                NotificationChannel(CH_ALERTS, "Avisos de agentes", NotificationManager.IMPORTANCE_HIGH).apply {
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 300, 150, 300)
                }
            )
        }
    }
}
