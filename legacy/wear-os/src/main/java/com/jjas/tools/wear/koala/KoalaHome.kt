package com.jjas.tools.wear.koala

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.jjas.tools.wear.desk.needArgb

/** One quota arc of the rainbow: [free] % left (null = no data), its colour and a short label. */
data class QuotaArc(val label: String, val free: Int?, val color: Color)


/**
 * The Koala in the middle with a rainbow of quota arcs over it (outer to inner),
 * each filled with what's left. Tap the Koala to pet it.
 */
@Composable
fun KoalaRainbow(arcs: List<QuotaArc>, sprite: Int, onPet: () -> Unit) {
    // Box as tall as the outer arc (radius ~ width / 2): no empty band above it.
    Box(Modifier.fillMaxWidth().height(112.dp), contentAlignment = Alignment.BottomCenter) {
        val anim = arcs.map { a ->
            val v by animateFloatAsState((a.free ?: 0).coerceIn(0, 100) / 100f, tween(700), label = a.label)
            v
        }
        Canvas(Modifier.size(width = 210.dp, height = 112.dp)) {
            val stroke = 9.dp.toPx()
            val gap = 4.dp.toPx()
            val cx = size.width / 2
            val cy = size.height - 6.dp.toPx() // the arcs' centre: just above the bottom edge
            arcs.forEachIndexed { i, a ->
                val r = size.width / 2 - stroke / 2 - i * (stroke + gap)
                if (r <= stroke) return@forEachIndexed
                val tl = Offset(cx - r, cy - r)
                val box = Size(2 * r, 2 * r)
                // Track: the full half circle, dim.
                drawArc(a.color.copy(alpha = 0.22f), 180f, 180f, false, tl, box,
                    style = Stroke(stroke, cap = StrokeCap.Round))
                // What's left, from the left end.
                if (a.free != null && anim[i] > 0.005f) {
                    drawArc(a.color, 180f, 180f * anim[i], false, tl, box,
                        style = Stroke(stroke, cap = StrokeCap.Round))
                }
            }
        }
        // Pixel art: scaled without smoothing so it stays crisp.
        Image(
            bitmap = ImageBitmap.imageResource(sprite),
            contentDescription = "Koala",
            filterQuality = FilterQuality.None,
            modifier = Modifier.size(86.dp).offset(y = 4.dp).clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onPet,
            ),
        )
    }
}

/** Legend under the rainbow: one column per arc, its label and the % left in the arc's colour. */
@Composable
fun QuotaLegend(arcs: List<QuotaArc>) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 30.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        arcs.forEach { a ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(a.label, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(a.free?.let { "$it%" } ?: "—", style = MaterialTheme.typography.labelMedium,
                    maxLines = 1, color = a.color, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Food, mood and energy bars. */
@Composable
fun NeedsBars(m: Mirror) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Colour by level, like the panel: green, amber below 50, red below 25.
        NeedBar("Comida", m.food, Color(needArgb(m.food)), Modifier.weight(1f))
        NeedBar("Ánimo", m.mood, Color(needArgb(m.mood)), Modifier.weight(1f))
        NeedBar("Energía", m.energy, Color(needArgb(m.energy)), Modifier.weight(1f))
    }
}

@Composable
private fun NeedBar(label: String, value: Int, color: Color, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        // The number too: the color is never the only clue.
        Text("$label $value%", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(
            Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                .background(color.copy(alpha = 0.25f)),
        ) {
            Box(
                Modifier.fillMaxHeight().fillMaxWidth(value / 100f)
                    .clip(RoundedCornerShape(4.dp)).background(color),
            )
        }
    }
}
