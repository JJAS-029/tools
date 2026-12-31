package com.jjas.tools.phone.brief

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.jjas.tools.phone.MainActivity
import com.jjas.tools.phone.R
import org.json.JSONObject
import java.time.LocalDate

/**
 * «Hoy» on the home screen: weather, what you can still spend today, the batteries and what's waiting for review.
 * It never asks the internet itself: the weather is the one «Hoy» or the summary got last; money and the phone
 * battery are read fresh (they're on the phone). Updated when «Hoy» loads, after a bank notice and every 30 min.
 */
class HoyWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) { update(ctx) }

    companion object {
        private fun prefs(ctx: Context) = ctx.getSharedPreferences("widget", Context.MODE_PRIVATE)

        /** Keep what the widget needs from a summary just built (weather and the watch/bike batteries). */
        fun save(ctx: Context, d: BriefData) {
            val o = JSONObject().put("ts", System.currentTimeMillis())
            d.nowTemp?.let { o.put("temp", it) }
            (BriefText.sky(d.nowCode ?: d.code))?.let { o.put("sky", it) }
            if (d.max != null && d.min != null) o.put("range", "${d.max}° / ${d.min}°")
            d.watchBat?.let { o.put("watch", it) }
            d.bikePct?.let { o.put("bike", it) }
            prefs(ctx).edit().putString("last", o.toString()).apply()
            update(ctx)
        }

        fun update(ctx: Context) = runCatching {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, HoyWidget::class.java))
            if (ids.isEmpty()) return@runCatching
            val v = views(ctx)
            mgr.updateAppWidget(ids, v)
        }

        private fun views(ctx: Context): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget_hoy)
            val last = runCatching { JSONObject(prefs(ctx).getString("last", "{}") ?: "{}") }.getOrDefault(JSONObject())
            val fresh = System.currentTimeMillis() - last.optLong("ts") < 6 * 3_600_000L
            v.setTextViewText(R.id.w_temp, if (fresh && last.has("temp")) "${last.getInt("temp")}°" else "--°")
            v.setTextViewText(R.id.w_sky, listOfNotNull(last.optString("sky").takeIf { fresh && it.isNotEmpty() },
                last.optString("range").takeIf { fresh && it.isNotEmpty() }).joinToString("\n").ifEmpty { "Al Día" })

            // Money: the same numbers as «Hoy» (Dinero + notices to review)
            val brief = ctx.getSharedPreferences("brief", Context.MODE_PRIVATE)
            val limit = brief.getLong("limitCents", 0)
            val today = LocalDate.now().toString()
            var spent = 0L; var pending = 0
            runCatching {
                val db = com.jjas.tools.phone.money.MoneyDb.get(ctx)
                val p = db.pending(); pending = p.size
                spent = com.jjas.tools.phone.money.Logic.spent(db.txs(from = today, to = today), p, today, today, java.time.ZoneId.systemDefault()).first
            }
            v.setTextViewText(R.id.w_money, when {
                limit > 0 && spent <= limit -> "Puedes gastar ${BriefText.money(limit - spent)}"
                limit > 0 -> "${BriefText.money(spent - limit)} arriba de tu límite"
                else -> "Hoy llevas ${BriefText.money(spent)}"
            })
            if (pending > 0) {
                v.setViewVisibility(R.id.w_review, View.VISIBLE)
                v.setTextViewText(R.id.w_review, "🔔 $pending")
            } else v.setViewVisibility(R.id.w_review, View.GONE)

            // Batteries: the phone's now; watch and bike as the summary knew them
            val bm = ctx.getSystemService(android.os.BatteryManager::class.java)
            val cel = bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
            val charging = runCatching { com.jjas.tools.phone.metro.BalanceServer.charging(ctx) }.getOrDefault(false)
            v.setTextViewText(R.id.w_bat, listOfNotNull(
                cel?.let { "📱 $it%" + if (charging) "⚡" else "" },
                last.optInt("watch", -1).takeIf { it >= 0 }?.let { "⌚ $it%" },
                last.optInt("bike", -1).takeIf { it >= 0 }?.let { "🚲 $it%" },
            ).joinToString("   "))

            // Tap: open the app (review if something is waiting)
            val open = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).apply { if (pending > 0) putExtra("review", true) }
            v.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(ctx, 9, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            return v
        }
    }
}
