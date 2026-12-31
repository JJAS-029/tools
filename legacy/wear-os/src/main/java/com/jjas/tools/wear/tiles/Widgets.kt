@file:SuppressLint("RestrictedApi") // Remote Compose APIs are still LIBRARY_GROUP-restricted

package com.jjas.tools.wear.tiles

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.compose.remote.creation.compose.action.PendingIntentAction
import androidx.compose.remote.creation.compose.layout.RemoteAlignment
import androidx.compose.remote.creation.compose.layout.RemoteArrangement
import androidx.compose.remote.creation.compose.layout.RemoteBox
import androidx.compose.remote.creation.compose.layout.RemoteColumn
import androidx.compose.remote.creation.compose.layout.RemoteComposable
import androidx.compose.remote.creation.compose.layout.RemoteImage
import androidx.compose.remote.creation.compose.layout.RemoteRow
import androidx.compose.remote.creation.compose.modifier.RemoteModifier
import androidx.compose.remote.creation.compose.modifier.clickable
import androidx.compose.remote.creation.compose.modifier.fillMaxSize
import androidx.compose.remote.creation.compose.modifier.fillMaxWidth
import androidx.compose.remote.creation.compose.modifier.height
import androidx.compose.remote.creation.compose.modifier.padding
import androidx.compose.remote.creation.compose.modifier.size
import androidx.compose.remote.creation.compose.modifier.width
import androidx.compose.remote.creation.compose.state.RemoteImageBitmap
import androidx.compose.remote.creation.compose.state.rc
import androidx.compose.remote.creation.compose.state.rdp
import androidx.compose.remote.creation.compose.state.rf
import androidx.compose.remote.creation.compose.state.rs
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.glance.wear.AssociateWithGlanceWearWidget
import androidx.glance.wear.GlanceWearWidget
import androidx.glance.wear.GlanceWearWidgetService
import androidx.glance.wear.WearWidgetBrush
import androidx.glance.wear.WearWidgetData
import androidx.glance.wear.WearWidgetDocument
import androidx.glance.wear.color
import androidx.glance.wear.core.ContainerInfo
import androidx.glance.wear.core.WearWidgetParams
import androidx.wear.compose.remote.material3.RemoteCircularProgressIndicator
import androidx.wear.compose.remote.material3.RemoteLinearProgressIndicator
import androidx.wear.compose.remote.material3.RemoteMaterialTheme
import androidx.wear.compose.remote.material3.RemoteProgressIndicatorDefaults
import androidx.wear.compose.remote.material3.RemoteText
import com.jjas.tools.wear.MainActivity
import com.jjas.tools.wear.battery.BattRepo
import com.jjas.tools.wear.battery.bikeState
import com.jjas.tools.wear.battery.fmtKm
import com.jjas.tools.wear.battery.levelColor
import com.jjas.tools.wear.desk.DeskRepo
import com.jjas.tools.wear.desk.fmtReset
import com.jjas.tools.wear.desk.fmtSpan
import com.jjas.tools.wear.koala.ActivityRepo
import com.jjas.tools.wear.koala.koalaNow
import com.jjas.tools.wear.koala.koalaSprite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId

/*
 * Wear Widgets (Wear OS 7): small 2x1 and large 2x2 cards. On the Galaxy Watch
 * several fit on one page; on older watches they show up as a full tile.
 */

private val BG = Color(0xFF1E1F22)
private val WHITE = Color.White
private val DIM = Color(0xFFC4C7C5)
private val CLAUDE = Color(com.jjas.tools.wear.desk.CLAUDE_ARGB)

private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

private fun initRepos(ctx: Context) {
    BattRepo.init(ctx)
    ActivityRepo.init(ctx)
    DeskRepo.init(ctx)
}

/** Asks the system to redraw every instance of these widgets (after data changed). */
fun refreshWidgets(ctx: Context, vararg widgets: GlanceWearWidget) {
    val app = ctx.applicationContext
    scope.launch { widgets.forEach { w -> runCatching { w.triggerUpdateAll(app) } } }
}

fun refreshKoala(ctx: Context) {
    refreshWidgets(ctx, KoalaWidget())
    refreshComplication(ctx, KoalaComplication::class.java)
}

fun refreshBike(ctx: Context) {
    refreshWidgets(ctx, BikeWidget(), KoalaWidget())
    refreshComplication(ctx, BikeComplication::class.java)
    refreshComplication(ctx, KoalaComplication::class.java)
}

fun refreshAgents(ctx: Context) {
    refreshWidgets(ctx, AgentsWidget(), KoalaWidget())
    refreshComplication(ctx, ClaudeComplication::class.java)
    refreshComplication(ctx, KoalaComplication::class.java)
}

private fun openApp(ctx: Context, route: String) = PendingIntentAction {
    PendingIntent.getActivity(
        ctx, route.hashCode(),
        Intent(ctx, MainActivity::class.java).putExtra("route", route)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

private fun large(p: WearWidgetParams) = p.containerType == ContainerInfo.CONTAINER_TYPE_LARGE ||
    p.containerType == ContainerInfo.CONTAINER_TYPE_TILE_COMPAT

private fun doc(content: @Composable @RemoteComposable () -> Unit): WearWidgetData =
    WearWidgetDocument(background = WearWidgetBrush.color(BG.rc)) { RemoteMaterialTheme { content() } }

// ---------- Shared pieces ----------
@RemoteComposable
@Composable
private fun Label(text: String, color: Color = WHITE, big: Boolean = false, small: Boolean = false) {
    RemoteText(
        text = text.rs,
        color = color.rc,
        style = when {
            big -> RemoteMaterialTheme.typography.titleLarge
            small -> RemoteMaterialTheme.typography.labelSmall
            else -> RemoteMaterialTheme.typography.labelMedium
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Ring with the value in the middle. */
@RemoteComposable
@Composable
private fun Ring(pct: Int, color: Color, value: String, sizeDp: Int) {
    RemoteBox(modifier = RemoteModifier.size(sizeDp.rdp), contentAlignment = RemoteAlignment.Center) {
        RemoteCircularProgressIndicator(
            progress = (pct.coerceIn(0, 100) / 100f).rf,
            modifier = RemoteModifier.fillMaxSize(),
            colors = RemoteProgressIndicatorDefaults.colors(color.rc, color.copy(alpha = 0.25f).rc),
            strokeWidth = (if (sizeDp > 60) 6 else 4).rdp,
        )
        Label(value, big = sizeDp > 60, small = sizeDp <= 60)
    }
}

@RemoteComposable
@Composable
private fun Bar(pct: Int, color: Color) {
    RemoteLinearProgressIndicator(
        progress = (pct.coerceIn(0, 100) / 100f).rf,
        modifier = RemoteModifier.width(34.rdp),
        colors = RemoteProgressIndicatorDefaults.colors(color.rc, color.copy(alpha = 0.25f).rc),
    )
}

/** Small card: ring (or picture) on the left, two lines on the right. */
@RemoteComposable
@Composable
private fun SmallCard(
    ctx: Context, route: String,
    left: @Composable @RemoteComposable () -> Unit,
    title: String, sub: String, extra: (@Composable @RemoteComposable () -> Unit)? = null,
) {
    RemoteRow(
        modifier = RemoteModifier.fillMaxSize().padding(horizontal = 12.rdp).clickable(openApp(ctx, route)),
        horizontalArrangement = RemoteArrangement.spacedBy(8.rdp),
        verticalAlignment = RemoteAlignment.CenterVertically,
    ) {
        left()
        RemoteColumn {
            Label(title)
            if (extra != null) extra() else Label(sub, DIM, small = true)
        }
    }
}

/** Large card: ring (or picture) on top, two lines below. */
@RemoteComposable
@Composable
private fun LargeCard(
    ctx: Context, route: String,
    top: @Composable @RemoteComposable () -> Unit,
    title: String, sub: String, extra: (@Composable @RemoteComposable () -> Unit)? = null,
) {
    RemoteColumn(
        modifier = RemoteModifier.fillMaxSize().padding(8.rdp).clickable(openApp(ctx, route)),
        horizontalAlignment = RemoteAlignment.CenterHorizontally,
        verticalArrangement = RemoteArrangement.Center,
    ) {
        top()
        RemoteBox(modifier = RemoteModifier.height(4.rdp)) {}
        Label(title)
        if (extra != null) extra() else Label(sub, DIM, small = true)
    }
}

// ---------------------------------------------------------------- Koala
class KoalaWidget : GlanceWearWidget() {
    override suspend fun provideWidgetData(context: Context, params: WearWidgetParams): WearWidgetData {
        initRepos(context)
        val m = koalaNow()
        val bmp = BitmapFactory.decodeResource(context.resources, koalaSprite(m.pose)).asImageBitmap()
        val big = large(params)
        val pic: @Composable @RemoteComposable () -> Unit = {
            RemoteImage(
                RemoteImageBitmap(bmp), "Koala".rs,
                RemoteModifier.size((if (big) 64 else 44).rdp), ContentScale.Fit, 1f.rf,
            )
        }
        val bars: @Composable @RemoteComposable () -> Unit = {
            RemoteRow(horizontalArrangement = RemoteArrangement.spacedBy(4.rdp)) {
                Bar(m.food, Color(com.jjas.tools.wear.desk.needArgb(m.food)))
                Bar(m.mood, Color(com.jjas.tools.wear.desk.needArgb(m.mood)))
                Bar(m.energy, Color(com.jjas.tools.wear.desk.needArgb(m.energy)))
            }
        }
        return doc {
            if (big) LargeCard(context, "koala", pic, m.text, "", bars)
            else SmallCard(context, "koala", pic, m.text, "", bars)
        }
    }
}

@AssociateWithGlanceWearWidget(KoalaWidget::class)
class KoalaWidgetService : GlanceWearWidgetService() {
    override val widget: GlanceWearWidget = KoalaWidget()
}

// ---------------------------------------------------------------- Agents
class AgentsWidget : GlanceWearWidget() {
    override suspend fun provideWidgetData(context: Context, params: WearWidgetParams): WearWidgetData {
        initRepos(context)
        // A quick reading if the PC is reachable; otherwise the last one saved.
        // No network here (rule W2): the screen and «Avisarme» keep DeskRepo.desk fresh.
        val now = System.currentTimeMillis()
        val d = DeskRepo.desk
        val c5 = d?.claude5h
        val pct = c5?.freePct ?: 0 // what's left, not what's used
        val color = Color(com.jjas.tools.wear.desk.quotaArgb(pct, com.jjas.tools.wear.desk.CLAUDE_ARGB))
        val title = when {
            d == null -> "Sin datos de la PC"
            System.currentTimeMillis() - d.ts > 10 * 60_000L -> "Sin conexión con la PC"
            d.needs != null -> "Claude te necesita"
            d.who != null -> "${d.who} trabaja"
            else -> "Nadie trabaja"
        }
        val sub = when {
            d == null -> "Ábrelo para conectar"
            now - d.ts > 10 * 60_000L -> "Hace ${fmtSpan(now - d.ts)}"
            c5 != null -> fmtReset(c5.resetTs, now)
            else -> ""
        }
        val value = if (c5 != null) "$pct%" else "—"
        val big = large(params)
        return doc {
            if (big) LargeCard(context, "agents", { Ring(pct, color, value, 72) }, title,
                (if (d != null && System.currentTimeMillis() - d.ts > 10 * 60_000L) null else d?.claudeWeek?.let { "Semana ${it.freePct}% libre" }) ?: sub)
            else SmallCard(context, "agents", { Ring(pct, color, value, 44) }, title, sub)
        }
    }
}

@AssociateWithGlanceWearWidget(AgentsWidget::class)
class AgentsWidgetService : GlanceWearWidgetService() {
    override val widget: GlanceWearWidget = AgentsWidget()
}

// ---------------------------------------------------------------- Bike
class BikeWidget : GlanceWearWidget() {
    override suspend fun provideWidgetData(context: Context, params: WearWidgetParams): WearWidgetData {
        initRepos(context)
        val now = System.currentTimeMillis()
        val s = bikeState(BattRepo.bike, now)
        val color = Color(levelColor(s.pct).toInt())
        val title = if (s.charged) "Bici · ${fmtKm(s.remaining)} km" else "Bici"
        val sub = when {
            !s.charged -> "Marca tu primera carga"
            s.etaTs > 0 -> "Cargar ~${dayName(s.etaTs, now)}"
            else -> "Registra tus viajes"
        }
        val pct = if (s.charged) s.pct else 0
        val value = if (s.charged) "${s.pct}%" else "—"
        val big = large(params)
        return doc {
            if (big) LargeCard(context, "bike", { Ring(pct, color, value, 72) }, title, sub)
            else SmallCard(context, "bike", { Ring(pct, color, value, 44) }, title, sub)
        }
    }

    private fun dayName(ts: Long, now: Long): String {
        val z = ZoneId.systemDefault()
        val d = Instant.ofEpochMilli(ts).atZone(z).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(z).toLocalDate()
        val days = java.time.temporal.ChronoUnit.DAYS.between(today, d)
        return when {
            d == today -> "hoy"
            d == today.plusDays(1) -> "mañana"
            days >= 7 -> "en $days días" // a weekday a week+ away reads like this weekend
            else -> listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")[d.dayOfWeek.value - 1]
        }
    }
}

@AssociateWithGlanceWearWidget(BikeWidget::class)
class BikeWidgetService : GlanceWearWidgetService() {
    override val widget: GlanceWearWidget = BikeWidget()
}
