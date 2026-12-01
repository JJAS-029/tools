package com.jjas.tools.wear.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * M3 Expressive wavy ring: the filled part is a wave, the rest a smooth track.
 * 250° arc with the gap at the bottom (same as the Fit 3 version).
 */
@Composable
fun WavyRing(pct: Int, color: Color, track: Color, modifier: Modifier = Modifier) {
    val p by animateFloatAsState(pct.coerceIn(0, 100) / 100f, tween(700), label = "ring")
    Canvas(modifier) {
        val stroke = 7.dp.toPx()
        val amp = 2.dp.toPx()
        val r = size.minDimension / 2 - stroke / 2 - amp
        val start = 145f
        val sweep = 250f
        val wave = 32f // degrees per wave (longer = calmer)
        val active = sweep * p
        val gap = if (p > 0.01f && p < 0.99f) 9f else 0f

        if (active + gap < sweep) {
            drawArc(
                color = track,
                startAngle = start + active + gap,
                sweepAngle = sweep - active - gap,
                useCenter = false,
                topLeft = Offset(center.x - r, center.y - r),
                size = Size(2 * r, 2 * r),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        if (active > 0.5f) {
            val path = Path()
            val steps = max(8, (active * 3).toInt())
            for (i in 0..steps) {
                val a = active * i / steps
                val rr = r + amp * sin(2 * Math.PI * a / wave).toFloat()
                val rad = Math.toRadians((start + a).toDouble())
                val x = center.x + rr * cos(rad).toFloat()
                val y = center.y + rr * sin(rad).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round))
        }
    }
}
