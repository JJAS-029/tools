package com.jjas.tools.wear.metro

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import com.jjas.tools.wear.R
import org.json.JSONArray

/**
 * Metro state on the watch (prefs): favorites, the trip in progress and the Tarjeta MI
 * balance. The real balance comes from the phone (it reads the card by NFC) and always
 * wins over the watch's own math. No network, no sensors: one alarm per trip at most.
 */
object MetroRepo {
    private lateinit var prefs: SharedPreferences
    private lateinit var app: Context

    var from by mutableStateOf<String?>(null)
    var to by mutableStateOf<String?>(null)
    var favorites by mutableStateOf<List<Pair<String, String>>>(emptyList())
        private set
    var last by mutableStateOf<Pair<String, String>?>(null)
        private set
    /** Balance in cents; -1 = unknown. */
    var balance by mutableStateOf(-1)
        private set
    /** When it was read from the card (0 = typed by hand / never). */
    var balanceReadTs by mutableStateOf(0L)
        private set
    var lastCharge by mutableStateOf(0)
        private set
    /** Trip in progress: its route and how many stations you've passed. */
    var trip by mutableStateOf<Route?>(null)
        private set
    var tripPos by mutableStateOf(0)
        private set

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        app = ctx.applicationContext
        prefs = app.getSharedPreferences("metro", Context.MODE_PRIVATE)
        favorites = pairs(prefs.getString("favs", null))
        last = pairs(prefs.getString("last", null)).firstOrNull()
        balance = prefs.getInt("balance", -1)
        balanceReadTs = prefs.getLong("balanceTs", 0)
        lastCharge = prefs.getInt("lastCharge", 0)
        val tf = prefs.getString("tripFrom", null); val tt = prefs.getString("tripTo", null)
        if (tf != null && tt != null) { trip = findRoute(tf, tt); tripPos = prefs.getInt("tripPos", 0) }
    }

    private fun pairs(s: String?): List<Pair<String, String>> = runCatching {
        val a = JSONArray(s ?: return emptyList())
        (0 until a.length()).map { a.getJSONArray(it).let { p -> p.getString(0) to p.getString(1) } }
    }.getOrDefault(emptyList())

    private fun pairsJson(l: List<Pair<String, String>>) = JSONArray().apply { l.forEach { put(JSONArray().put(it.first).put(it.second)) } }.toString()

    // ---------- Favorites ----------
    fun isFavorite(a: String, b: String) = (a to b) in favorites
    fun addFavorite(a: String, b: String) {
        if (isFavorite(a, b)) return
        favorites = (favorites + (a to b)).takeLast(3)
        prefs.edit().putString("favs", pairsJson(favorites)).apply()
    }
    fun removeFavorite(i: Int) {
        favorites = favorites.filterIndexed { j, _ -> j != i }
        prefs.edit().putString("favs", pairsJson(favorites)).apply()
    }

    // ---------- Trip ----------
    /** Starts the trip and charges the Metro fare (automatic charge, decided 2026-12-07). */
    fun startTrip(r: Route, now: Long): Boolean {
        trip = r; tripPos = 0
        last = r.from to r.to
        val low = applyCharge(Fare.METRO)
        // Trip + charge in one write (battery audit 6, H6).
        prefs.edit().putString("tripFrom", r.from).putString("tripTo", r.to).putInt("tripPos", 0)
            .putString("last", pairsJson(listOf(r.from to r.to)))
            .putInt("balance", balance).putInt("lastCharge", lastCharge).apply()
        scheduleAlert(now)
        return low
    }

    /** «Llegué a la siguiente». Returns the stop reached. */
    fun advance(now: Long): Stop? {
        val r = trip ?: return null
        val stops = stopsOf(r)
        if (tripPos >= stops.size) return null
        tripPos++
        prefs.edit().putInt("tripPos", tripPos).apply()
        scheduleAlert(now)
        return stops[tripPos - 1]
    }

    /** One station back (a double tap in the car); the time alert is rescheduled (usability audit 2, #3). */
    fun stepBack(now: Long) {
        if (trip == null || tripPos <= 0) return
        tripPos--
        prefs.edit().putInt("tripPos", tripPos).apply()
        scheduleAlert(now)
    }

    /** You recharged without the phone at hand: add it (the next card read corrects it anyway). */
    fun recharge(cents: Int) {
        if (cents <= 0) return
        balance = balance.coerceAtLeast(0) + cents; lastCharge = 0
        prefs.edit().putInt("balance", balance).putInt("lastCharge", 0).apply()
    }

    fun exactAlarms(): Boolean = app.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun finishTrip() {
        trip = null; tripPos = 0
        prefs.edit().remove("tripFrom").remove("tripTo").remove("tripPos").apply()
        MetroAlarm.cancel(app)
    }

    /**
     * One alarm by time: at the estimated arrival to the station before yours (so it
     * vibrates «bajas en la siguiente»). Rescheduled when you advance by hand.
     */
    private fun scheduleAlert(now: Long) {
        val r = trip ?: return
        val stops = stopsOf(r)
        val left = stops.size - tripPos
        if (left <= 1) { MetroAlarm.cancel(app); return }
        val transfersLeft = stops.drop(tripPos).dropLast(1).count { it.transferHere }
        val at = now + ((left - 1) * MIN_PER_STOP + transfersLeft * MIN_PER_TRANSFER) * 60_000L
        MetroAlarm.schedule(app, at, stops.last().station)
    }

    // ---------- Tarjeta MI ----------
    /** Charges a fare; true if it just went below 2 trips (warn once). */
    fun charge(f: Fare): Boolean {
        val low = applyCharge(f)
        prefs.edit().putInt("balance", balance).putInt("lastCharge", lastCharge).apply()
        return low
    }

    /** The charge in memory only (the caller saves). */
    private fun applyCharge(f: Fare): Boolean {
        if (balance < 0 || !canPay(balance, f)) return false // not enough: never charge (or fake) it
        val before = balance
        balance = (balance - f.cents).coerceAtLeast(0)
        lastCharge = before - balance
        return crossedLow(before, balance)
    }

    fun undoCharge() {
        if (lastCharge <= 0 || balance < 0) return
        balance += lastCharge
        lastCharge = 0
        prefs.edit().putInt("balance", balance).putInt("lastCharge", 0).apply()
    }

    fun setManual(cents: Int) {
        balance = cents.coerceAtLeast(0); balanceReadTs = 0; lastCharge = 0
        prefs.edit().putInt("balance", balance).putLong("balanceTs", 0).putInt("lastCharge", 0).apply()
    }

    /** The phone read the card: that is the truth. */
    fun setFromCard(cents: Int, ts: Long) {
        if (ts <= balanceReadTs) return
        balance = cents; balanceReadTs = ts; lastCharge = 0
        prefs.edit().putInt("balance", cents).putLong("balanceTs", ts).putInt("lastCharge", 0).apply()
    }
}

/** The single alarm of a trip: vibrates and notifies «bajas en la siguiente». */
object MetroAlarm {
    private fun pending(ctx: Context, dest: String = "") = PendingIntent.getBroadcast(ctx, 71,
        Intent(ctx, MetroAlarmReceiver::class.java).putExtra("dest", dest),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun schedule(ctx: Context, at: Long, dest: String) {
        // Exact: an inexact alarm got a 27-minute window in the test (it would warn after your stop).
        // One alarm per trip, rescheduled only when you advance: no battery cost to speak of.
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(ctx, dest))
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(ctx, dest))
    }

    fun cancel(ctx: Context) = ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx))

    fun notify(ctx: Context, title: String, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("metro", "Metro: aviso al bajar", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, 72,
            Intent(ctx, com.jjas.tools.wear.MainActivity::class.java).putExtra("route", "metrotrip")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, "metro")
            .setSmallIcon(R.drawable.ic_stat_metro)
            .setContentTitle(title).setContentText(text)
            .setContentIntent(open).setAutoCancel(true)
            .setSilent(true) // the receiver already vibrates: one vibration, not two (H5)
            .build()
        runCatching { nm.notify(70, n) }
    }
}

class MetroAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        MetroAlarm.notify(ctx, "Bajas en la siguiente", i.getStringExtra("dest").orEmpty())
        runCatching {
            ctx.getSystemService(android.os.Vibrator::class.java)
                .vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 500, 200, 500), -1))
        }
    }
}

/** Tarjeta MI balance from the phone (it reads the card by NFC). */
class MetroCardService : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        events.forEach { e ->
            if (e.type != DataEvent.TYPE_CHANGED || e.dataItem.uri.path != CARD_PATH) return@forEach
            val m = DataMapItem.fromDataItem(e.dataItem).dataMap
            MetroRepo.init(this)
            MetroRepo.setFromCard(m.getInt("cents"), m.getLong("ts"))
        }
    }
}

const val CARD_PATH = "/metro/card"
