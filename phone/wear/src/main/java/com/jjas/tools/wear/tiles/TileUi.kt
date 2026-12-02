package com.jjas.tools.wear.tiles

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.degrees
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.Arc
import androidx.wear.protolayout.LayoutElementBuilders.ArcLine
import androidx.wear.protolayout.LayoutElementBuilders.Box
import androidx.wear.protolayout.LayoutElementBuilders.FontStyle
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.LayoutElementBuilders.Text
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.TileBuilders
import com.jjas.tools.wear.MainActivity

/** Small helpers so the three tiles share one look (M3 dark, big number, gauge). */
const val WHITE = 0xFFFFFFFF.toInt()
const val DIM = 0xFFC4C7C5.toInt()

/** Gauge: 250° from the lower left, like the WavyRing in the app. */
const val GAUGE_START = -125f
const val GAUGE_SWEEP = 250f

fun text(s: String, size: Float, color: Int = WHITE, bold: Boolean = false, lines: Int = 1): Text =
    Text.Builder()
        .setText(s)
        .setMaxLines(lines)
        .setFontStyle(
            FontStyle.Builder().setSize(sp(size)).setColor(argb(color))
                .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL)
                .build()
        )
        .build()

fun space(h: Float): Spacer = Spacer.Builder().setHeight(dp(h)).build()

private fun arc(sweep: Float, color: Int, thick: Float): Arc = Arc.Builder()
    .setAnchorAngle(degrees(GAUGE_START))
    .setAnchorType(LayoutElementBuilders.ARC_ANCHOR_START)
    .addContent(ArcLine.Builder().setLength(degrees(sweep)).setThickness(dp(thick)).setColor(argb(color)).build())
    .build()

/** Gauge track + value, filling the whole tile; [pct] 0..100. */
fun gauge(pct: Int, color: Int, thick: Float = 8f): LayoutElement = Box.Builder()
    .setWidth(expand()).setHeight(expand())
    .addContent(arc(GAUGE_SWEEP, (color and 0x00FFFFFF) or 0x40000000, thick))
    .addContent(arc(GAUGE_SWEEP * pct.coerceIn(0, 100) / 100f, color, thick))
    .build()

/** Horizontal bar [pct] 0..100. */
fun bar(pct: Int, color: Int, width: Float = 38f): LayoutElement {
    fun bg(c: Int) = ModifiersBuilders.Modifiers.Builder().setBackground(
        ModifiersBuilders.Background.Builder().setColor(argb(c))
            .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(3f)).build()).build()
    ).build()
    val fill = (width * pct.coerceIn(0, 100) / 100f).coerceAtLeast(0.1f)
    return Box.Builder().setWidth(dp(width)).setHeight(dp(6f))
        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_START)
        .setModifiers(bg((color and 0x00FFFFFF) or 0x40000000))
        .addContent(Box.Builder().setWidth(dp(fill)).setHeight(dp(6f)).setModifiers(bg(color)).build())
        .build()
}

/** Tap anywhere: opens the app on [route]. */
fun openApp(ctx: Context, route: String): ModifiersBuilders.Modifiers =
    ModifiersBuilders.Modifiers.Builder().setClickable(
        ModifiersBuilders.Clickable.Builder().setId("open_$route").setOnClick(
            ActionBuilders.LaunchAction.Builder().setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(ctx.packageName)
                    .setClassName(MainActivity::class.java.name)
                    .addKeyToExtraMapping("route", ActionBuilders.AndroidStringExtra.Builder().setValue(route).build())
                    .build()
            ).build()
        ).build()
    ).build()

/** Root: the content centred over the whole tile, tappable. */
fun root(ctx: Context, route: String, vararg layers: LayoutElement): LayoutElement {
    val b = Box.Builder().setWidth(expand()).setHeight(expand()).setModifiers(openApp(ctx, route))
    layers.forEach { b.addContent(it) }
    return b.build()
}

fun column(vararg items: LayoutElement): LayoutElement {
    val c = LayoutElementBuilders.Column.Builder()
        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
    items.forEach { c.addContent(it) }
    return c.build()
}

fun row(vararg items: LayoutElement): LayoutElement {
    val r = LayoutElementBuilders.Row.Builder().setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
    items.forEachIndexed { i, it ->
        if (i > 0) r.addContent(Spacer.Builder().setWidth(dp(6f)).build())
        r.addContent(it)
    }
    return r.build()
}

fun tile(layout: LayoutElement, freshMs: Long, resVersion: String = RES_VERSION): TileBuilders.Tile =
    TileBuilders.Tile.Builder()
        .setResourcesVersion(resVersion)
        .setFreshnessIntervalMillis(freshMs)
        .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout))
        .build()

const val RES_VERSION = "1"
