package com.jjas.tools.wear.battery

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.jjas.tools.wear.places.RouteTrack
import com.jjas.tools.wear.places.addFix

/**
 * A bike ride tracked by another app (Samsung Health): we can't start our own exercise
 * (it would stop theirs) and Health Services doesn't share the distance, so we follow
 * the GPS ourselves while it lasts. Location updates go to [ShadowReceiver] even with
 * the app closed, which needs location "all the time".
 */
object ShadowRide {
    private const val TAG = "Ride"
    private const val PREFS = "shadow"
    private const val MAX_MS = 6 * 3_600_000L

    /** After a reboot the location request is gone: forget a ride left half-way. */
    fun reset(ctx: Context) {
        if (active(ctx)) save(ctx, RouteTrack(), false)
    }

    fun canRun(ctx: Context): Boolean {
        fun ok(p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        val bg = Build.VERSION.SDK_INT < 29 || ok(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        return ok(Manifest.permission.ACCESS_FINE_LOCATION) && bg
    }

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun active(ctx: Context) = prefs(ctx).getBoolean("active", false)

    private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 3, Intent(ctx, ShadowReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE, // mutable: the location rides in the intent
    )

    @SuppressLint("MissingPermission")
    fun start(ctx: Context) {
        if (active(ctx)) return
        if (!canRun(ctx)) {
            Log.w(TAG, "shadow ride: no background location permission")
            return
        }
        save(ctx, RouteTrack(), true)
        prefs(ctx).edit().putLong("startTs", System.currentTimeMillis()).apply()
        // Passive: we don't turn the GPS on, we only hear the fixes Samsung Health already asks for.
        val req = LocationRequest.Builder(Priority.PRIORITY_PASSIVE, 5_000)
            .setMinUpdateIntervalMillis(5_000)
            .setMaxUpdateDelayMillis(30_000) // fixes in batches: fewer wake-ups (rule D4)
            .build()
        LocationServices.getFusedLocationProviderClient(ctx).requestLocationUpdates(req, pending(ctx))
            .addOnSuccessListener { Log.i(TAG, "shadow ride: following the GPS") }
            .addOnFailureListener { Log.w(TAG, "shadow ride: GPS failed", it); save(ctx, RouteTrack(), false) }
    }

    /** Stops following the GPS; returns the km measured (0 if it wasn't running). */
    fun stop(ctx: Context): Double {
        if (!active(ctx)) return 0.0
        LocationServices.getFusedLocationProviderClient(ctx).removeLocationUpdates(pending(ctx))
        val km = load(ctx).meters / 1000.0
        save(ctx, RouteTrack(), false)
        Log.i(TAG, "shadow ride: ${"%.2f".format(km)} km")
        return km
    }

    internal fun onFixes(ctx: Context, result: LocationResult) {
        if (!active(ctx)) return
        // The other app's "ride ended" never came (crash, reboot): give up after 6 h.
        if (System.currentTimeMillis() - prefs(ctx).getLong("startTs", 0) > MAX_MS) {
            Log.i(TAG, "shadow ride: too long, stopping")
            stop(ctx)
            return
        }
        val old = load(ctx)
        var t = old
        for (l in result.locations) t = addFix(t, l.latitude, l.longitude, l.accuracy, l.time)
        if (t != old) save(ctx, t, true)
        Log.i(TAG, "shadow ride: ${result.locations.size} fixes, ${"%.0f".format(t.meters)} m")
    }

    private fun load(ctx: Context): RouteTrack {
        val p = prefs(ctx)
        return RouteTrack(
            p.getFloat("meters", 0f).toDouble(),
            if (p.contains("lat")) p.getString("lat", "")!!.toDouble() else Double.NaN,
            if (p.contains("lon")) p.getString("lon", "")!!.toDouble() else Double.NaN,
            p.getLong("ts", 0),
        )
    }

    private fun save(ctx: Context, t: RouteTrack, active: Boolean) {
        val e = prefs(ctx).edit().putBoolean("active", active).putFloat("meters", t.meters.toFloat())
            .putLong("ts", t.ts)
        // Coordinates as text: a Float loses ~1 m of precision, enough to add jitter to the distance.
        if (t.lat.isNaN()) e.remove("lat").remove("lon")
        else e.putString("lat", t.lat.toString()).putString("lon", t.lon.toString())
        e.apply()
    }
}

/** GPS fixes while another app's bike ride lasts. */
class ShadowReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        LocationResult.extractResult(intent)?.let { ShadowRide.onFixes(ctx, it) }
    }
}
