package com.jjas.tools.wear.tiles

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.jjas.tools.wear.MainActivity
import com.jjas.tools.wear.R
import com.jjas.tools.wear.battery.BattRepo
import com.jjas.tools.wear.battery.bikeState
import com.jjas.tools.wear.desk.DeskRepo
import com.jjas.tools.wear.koala.ActivityRepo
import com.jjas.tools.wear.koala.koalaNow

/*
 * Complications: small data on the watch face. Each one gives a gauge
 * (RANGED_VALUE) or a short text (SHORT_TEXT), whichever the face slot wants.
 */

private fun text(s: String) = PlainComplicationText.Builder(s).build()

/** One value 0..100 as a gauge or a short text, with icon and tap-to-open. */
private fun data(
    ctx: Context, type: ComplicationType, pct: Int?, label: String, desc: String, icon: Int, route: String,
): ComplicationData? {
    val img = MonochromaticImage.Builder(Icon.createWithResource(ctx, icon)).build()
    val tap = PendingIntent.getActivity(
        ctx, route.hashCode(),
        Intent(ctx, MainActivity::class.java).putExtra("route", route)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val value = pct?.let { "$it%" } ?: "—"
    return when (type) {
        ComplicationType.RANGED_VALUE ->
            RangedValueComplicationData.Builder((pct ?: 0).toFloat(), 0f, 100f, text(desc))
                .setText(text(value)).setTitle(text(label))
                .setMonochromaticImage(img).setTapAction(tap).build()
        ComplicationType.SHORT_TEXT ->
            ShortTextComplicationData.Builder(text(value), text(desc))
                .setTitle(text(label)).setMonochromaticImage(img).setTapAction(tap).build()
        else -> null
    }
}

private fun initRepos(ctx: Context) {
    BattRepo.init(ctx)
    ActivityRepo.init(ctx)
    DeskRepo.init(ctx)
}

/** Asks the watch face to redraw a complication (after its data changed). */
fun refreshComplication(ctx: Context, cls: Class<*>) {
    runCatching {
        ComplicationDataSourceUpdateRequester.create(ctx, ComponentName(ctx, cls)).requestUpdateAll()
    }
}

/** What's left of Claude's 5-hour window. */
class ClaudeComplication : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        initRepos(this)
        val q = DeskRepo.desk?.claude5h
        return data(this, request.complicationType, q?.freePct, "Claude",
            q?.let { "Claude: ${it.freePct}% libre" } ?: "Claude: sin datos",
            R.drawable.ic_stat_agent, "agents")
    }

    override fun getPreviewData(type: ComplicationType) =
        data(this, type, 68, "Claude", "Claude: 68% libre", R.drawable.ic_stat_agent, "agents")
}

/** Bike battery. */
class BikeComplication : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        initRepos(this)
        val s = bikeState(BattRepo.bike, System.currentTimeMillis())
        val pct = if (s.charged) s.pct else null
        return data(this, request.complicationType, pct, "Bici",
            pct?.let { "Bici: $it%" } ?: "Bici: sin carga", R.drawable.ic_stat_bike, "bike")
    }

    override fun getPreviewData(type: ComplicationType) =
        data(this, type, 84, "Bici", "Bici: 84%", R.drawable.ic_stat_bike, "bike")
}

/** The Koala's overall state: average of food, mood and energy. */
class KoalaComplication : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        initRepos(this)
        val m = koalaNow()
        val avg = (m.food + m.mood + m.energy) / 3
        return data(this, request.complicationType, avg, "Koala", "Koala: ${m.text}",
            R.drawable.ic_stat_koala, "koala")
    }

    override fun getPreviewData(type: ComplicationType) =
        data(this, type, 80, "Koala", "Koala: ¡Vamos muy bien hoy!", R.drawable.ic_stat_koala, "koala")
}
