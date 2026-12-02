package com.jjas.tools.wear.tiles

import android.content.Context
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.LayoutElementBuilders.Image
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.jjas.tools.wear.battery.BattRepo
import com.jjas.tools.wear.battery.bikeState
import com.jjas.tools.wear.battery.fmtKm
import com.jjas.tools.wear.battery.levelColor
import com.jjas.tools.wear.desk.DeskRepo
import com.jjas.tools.wear.desk.fmtReset
import com.jjas.tools.wear.desk.fmtSpan
import com.jjas.tools.wear.koala.ActivityRepo
import com.jjas.tools.wear.koala.Pose
import com.jjas.tools.wear.koala.koalaNow
import com.jjas.tools.wear.koala.koalaSprite
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId
import kotlin.concurrent.thread

private fun initRepos(ctx: Context) {
    BattRepo.init(ctx)
    ActivityRepo.init(ctx)
    DeskRepo.init(ctx)
}

/** Asks the system to redraw a tile (after its data changed). */
fun refreshTile(ctx: Context, cls: Class<out TileService>) {
    runCatching { TileService.getUpdater(ctx).requestUpdate(cls) }
}

private fun noResources(req: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
    Futures.immediateFuture(ResourceBuilders.Resources.Builder().setVersion(req.version).build())

// ---------------------------------------------------------------- Koala
class KoalaTile : TileService() {
    override fun onTileRequest(req: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        initRepos(this)
        val m = koalaNow()
        val layout = root(
            this, "koala",
            column(
                Image.Builder().setResourceId(m.pose.name).setWidth(dp(84f)).setHeight(dp(84f)).build(),
                text(m.text, 14f, bold = true),
                space(6f),
                row(bar(m.food, FOOD), bar(m.mood, MOOD), bar(m.energy, ENERGY)),
                space(2f),
                text("Comida · Ánimo · Energía", 10f, DIM),
            ),
        )
        return Futures.immediateFuture(tile(layout, 15 * 60_000L))
    }

    override fun onTileResourcesRequest(
        req: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> {
        val b = ResourceBuilders.Resources.Builder().setVersion(req.version)
        Pose.entries.forEach { p ->
            b.addIdToImageMapping(
                p.name,
                ResourceBuilders.ImageResource.Builder().setAndroidResourceByResId(
                    ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(koalaSprite(p)).build()
                ).build(),
            )
        }
        return Futures.immediateFuture(b.build())
    }

    companion object {
        const val FOOD = 0xFF5BC46A.toInt()
        const val MOOD = 0xFFFFB0CD.toInt()
        const val ENERGY = 0xFFFFD27A.toInt()
    }
}

// ---------------------------------------------------------------- Agents
class AgentsTile : TileService() {
    override fun onTileRequest(req: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        initRepos(this)
        val out = SettableFuture.create<TileBuilders.Tile>()
        // A quick reading if the PC is reachable; otherwise the last one saved.
        thread {
            if (DeskRepo.hasLanPermission(this)) runBlocking { withTimeoutOrNull(7_000) { DeskRepo.fetch() } }
            out.set(build())
        }
        return out
    }

    private fun build(): TileBuilders.Tile {
        val now = System.currentTimeMillis()
        val d = DeskRepo.desk
        val c5 = d?.claude5h
        val pct = c5?.usedPct ?: 0
        val color = when {
            pct >= 90 -> 0xFFFF6B6B.toInt()
            pct >= 70 -> 0xFFFFB74D.toInt()
            else -> CLAUDE
        }
        val status = when {
            d == null -> "Sin datos de la PC"
            d.needs != null -> "Claude te necesita"
            d.who != null -> "${d.who} trabajando"
            else -> "Nadie trabaja"
        }
        val sub = when {
            d == null -> "Ábrelo para conectar"
            now - d.ts > 10 * 60_000L -> "Hace ${fmtSpan(now - d.ts)}"
            d.claudeWeek != null -> "Semana ${d.claudeWeek.usedPct}%"
            else -> ""
        }
        val layout = root(
            this, "agents",
            gauge(pct, color),
            column(
                text("Claude · 5 h", 12f, DIM),
                text(if (c5 != null) "$pct%" else "—", 34f, bold = true),
                text(if (c5 != null) fmtReset(c5.resetTs, now) else "", 11f, DIM),
                space(8f),
                text(status, 13f, bold = true),
                text(sub, 11f, DIM),
            ),
        )
        // Refresh often while an agent works.
        return tile(layout, if (d?.working == true) 2 * 60_000L else 10 * 60_000L)
    }

    override fun onTileResourcesRequest(req: RequestBuilders.ResourcesRequest) = noResources(req)

    companion object { const val CLAUDE = 0xFFE08A6A.toInt() }
}

// ---------------------------------------------------------------- Bike
class BikeTile : TileService() {
    override fun onTileRequest(req: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        initRepos(this)
        val now = System.currentTimeMillis()
        val s = bikeState(BattRepo.bike, now)
        val color = levelColor(s.pct).toInt()
        val sub = when {
            !s.charged -> "Marca tu primera carga"
            s.etaTs > 0 -> "Cargar ~${dayName(s.etaTs, now)}"
            else -> "Registra tus viajes"
        }
        val layout = root(
            this, "bike",
            gauge(if (s.charged) s.pct else 0, color),
            column(
                text("Bici", 12f, DIM),
                text(if (s.charged) "${s.pct}%" else "—", 34f, bold = true),
                text(if (s.charged) "${fmtKm(s.remaining)} km" else "", 13f),
                space(6f),
                text(sub, 11f, DIM),
            ),
        )
        return Futures.immediateFuture(tile(layout, 60 * 60_000L))
    }

    override fun onTileResourcesRequest(req: RequestBuilders.ResourcesRequest) = noResources(req)

    private fun dayName(ts: Long, now: Long): String {
        val z = ZoneId.systemDefault()
        val d = Instant.ofEpochMilli(ts).atZone(z).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(z).toLocalDate()
        return when (d) {
            today -> "hoy"
            today.plusDays(1) -> "mañana"
            else -> listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")[d.dayOfWeek.value - 1]
        }
    }
}
