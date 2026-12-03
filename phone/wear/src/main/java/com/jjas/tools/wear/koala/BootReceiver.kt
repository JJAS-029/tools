package com.jjas.tools.wear.koala

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * The Koala no longer counts steps (no alarms, no sensor). What's left:
 * - [BootReceiver]: after a reboot, forget a bike ride from another app left half-way.
 * - [cancelOldStepAlarm]: removes the hourly step alarm older versions scheduled.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) com.jjas.tools.wear.battery.ShadowRide.reset(ctx)
    }
}

fun cancelOldStepAlarm(ctx: Context) {
    val pi = PendingIntent.getBroadcast(
        ctx, 9, Intent().setClassName(ctx, "com.jjas.tools.wear.koala.StepAlarm"),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
    ) ?: return
    ctx.getSystemService(AlarmManager::class.java).cancel(pi)
    pi.cancel()
    ctx.getSharedPreferences("steps", Context.MODE_PRIVATE).edit().clear().apply()
}
