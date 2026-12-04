package com.jjas.tools.wear.battery

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.Wearable

/**
 * A bike ride tracked by another app (Samsung Health). We can't read its distance on
 * the watch, and following the GPS ourselves didn't work (Samsung Health doesn't share
 * its fixes and background location is throttled: 0 m on 2026-12-03). So we only note
 * the ride and, when it ends, ask the phone: it reads the real km from Health Connect
 * and sends them back (see [PhoneRidesService]). No GPS, no wake-ups during the ride.
 */
object ShadowRide {
    private const val TAG = "Ride"
    private const val PREFS = "shadow"
    const val ASK_PATH = "/bike/ask"

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun active(ctx: Context) = prefs(ctx).getBoolean("active", false)

    /** After a reboot: forget a ride left half-way (the phone still finds it in Health Connect). */
    fun reset(ctx: Context) {
        if (active(ctx)) prefs(ctx).edit().putBoolean("active", false).apply()
    }

    fun start(ctx: Context) {
        if (active(ctx)) return
        prefs(ctx).edit().putBoolean("active", true).putLong("startTs", System.currentTimeMillis()).apply()
        Log.i(TAG, "other app's bike ride started")
    }

    /** The ride ended: ask the phone for its km (once; the phone retries until Samsung Health shares it). */
    fun stop(ctx: Context) {
        if (!active(ctx)) return
        prefs(ctx).edit().putBoolean("active", false).apply()
        Log.i(TAG, "other app's bike ride ended: asking the phone")
        askPhone(ctx)
    }

    fun askPhone(ctx: Context) {
        val app = ctx.applicationContext
        Wearable.getNodeClient(app).connectedNodes.addOnSuccessListener { nodes ->
            nodes.forEach { Wearable.getMessageClient(app).sendMessage(it.id, ASK_PATH, ByteArray(0)) }
            Log.i(TAG, "asked ${nodes.size} node(s) for the ride")
        }
    }
}
