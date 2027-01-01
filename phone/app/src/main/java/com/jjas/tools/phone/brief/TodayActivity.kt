@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.jjas.tools.phone.brief

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.animation.core.animateFloat
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Event
import com.jjas.tools.phone.ui.M3Shapes
import com.jjas.tools.phone.ui.OnPastel
import com.jjas.tools.phone.ui.ShapeIcon
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle as JTextStyle
import java.util.Locale

/** «Hoy»: the summary as a screen (tonal dark). Opened from the morning/night notification or the app. */
class TodayActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { com.jjas.tools.phone.ui.theme.JJASToolsTheme { TodayScreen() } }
    }
}

// Tonal dark palette (same as the mockup), fixed: this screen is always dark
/**
 * Al Día's tonal palette, dark or light (follows the theme: system or your choice in Ajustes).
 * Accents work both as text on [card] and as a background under their «on» color.
 */
internal object P {
    var dark by androidx.compose.runtime.mutableStateOf(true)
    private fun c(d: Long, l: Long) = Color(if (dark) d else l)
    val bg get() = c(0xFF141218, 0xFFFEF7FF); val card get() = c(0xFF211F26, 0xFFF3EDF7)
    val text get() = c(0xFFE6E0E9, 0xFF1D1B20); val dim get() = c(0xFFCAC4D0, 0xFF49454F)
    val violet get() = c(0xFFD0BCFF, 0xFF6750A4); val onViolet get() = c(0xFF381E72, 0xFFFFFFFF)
    val green get() = c(0xFFA8DAB5, 0xFF146C2E); val onGreen get() = c(0xFF0F3A1B, 0xFFFFFFFF)
    val peach get() = c(0xFFFFB68A, 0xFF8B4A1F); val onPeach get() = c(0xFF4A1D00, 0xFFFFFFFF)
    val blue get() = c(0xFF9ECAFF, 0xFF0061A4)
    val pink get() = c(0xFFFFB1C8, 0xFFB3265E); val red get() = c(0xFFFFB4AB, 0xFFBA1A1A)
    val agendaBg get() = c(0xFF3A2A22, 0xFFFFDBCB); val agendaFg get() = c(0xFFFFDBCB, 0xFF341100)
    val moneyBg get() = c(0xFF1E3324, 0xFFC6EFCF); val moneyFg get() = c(0xFFC6EFCF, 0xFF00391C)
    /** Pills off, keys, empty boxes. */
    val chip get() = c(0xFF2B2930, 0xFFE7E0EC); val chipStrong get() = c(0xFF4A4458, 0xFFD3C8E6)
    val faint get() = c(0x22FFFFFF, 0x14000000); val bar get() = c(0xFF1D1B22, 0xFFF3EDF7)
    val heroA get() = c(0xFF2F2A45, 0xFFEADDFF); val heroB get() = c(0xFF1F1D29, 0xFFF3EDF7)
}

@Composable
internal fun TodayScreen(inTab: Boolean = false) {
    val ctx = LocalContext.current
    val fresh = remember { Brief.cachedToday() }
    var data by remember { mutableStateOf(fresh) }
    var tick by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(fresh == null) }
    LaunchedEffect(tick) {
        if (tick == 0 && fresh != null) return@LaunchedEffect   // came back to the tab: what it had is recent
        loading = true; data = runCatching { Brief.today(ctx) }.getOrNull() ?: data; loading = false
    }

    Box(Modifier.fillMaxSize().background(P.bg)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
                .then(if (inTab) Modifier.padding(bottom = 90.dp) else Modifier.navigationBarsPadding())
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Header(loading) { tick++ }
            val d = data
            if (d == null) {
                if (!loading) Text("No pude armar el resumen. Toca ↻ para intentar otra vez.", color = P.dim)
            } else {
                Weather(d)
                if (d.agenda.isNotEmpty()) Agenda(d.agenda)
                Batteries(d) { tick++ }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    d.sleepMin?.let { s ->
                        Stat("Sueño", "${s / 60} h ${"%02d".format(s % 60)}", BriefText.vsWeek(s, d.sleepAvgMin, true),
                            d.sleepAvgMin?.let { s.toFloat() / (it * 1.25f) } ?: (s / 540f), P.violet, Modifier.weight(1f))
                    }
                    d.steps?.let { st ->
                        Stat("Pasos hoy", String.format(Locale.US, "%,d", st), BriefText.vsWeek(st, d.stepsAvg, false),
                            d.stepsAvg?.let { st.toFloat() / (it * 1.25f) } ?: (st / 10_000f), P.green, Modifier.weight(1f))
                    }
                }
                Money(d) { tick++ }
            }
        }
    }
}

@Composable
private fun Header(loading: Boolean, refresh: () -> Unit) {
    val today = LocalDate.now()
    val es = Locale("es", "MX")
    val h = LocalTime.now().hour
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(today.dayOfWeek.getDisplayName(JTextStyle.FULL, es).replaceFirstChar { it.uppercase() } +
                " ${today.dayOfMonth} de " + today.month.getDisplayName(JTextStyle.FULL, es), color = P.dim, fontSize = 13.sp)
            Text(when { h < 12 -> "Buenos días"; h < 19 -> "Buenas tardes"; else -> "Buenas noches" },
                color = P.text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        }
        if (loading) CircularProgressIndicator(Modifier.size(24.dp), color = P.violet, strokeWidth = 2.5.dp)
        else IconButton(onClick = refresh) { Icon(Icons.Rounded.Refresh, "Actualizar", tint = P.dim) }
    }
}

@Composable
private fun Card(bg: Color = P.card, radius: Dp = 26.dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(radius)).background(bg).padding(16.dp)) { content() }
}

/** Sky colors by weather and hour (day blue, dusk warm, night deep). */
private fun sky(code: Int?, hour: Int): List<Color> {
    val night = hour < 6 || hour >= 20
    val dusk = hour in 17..19 || hour in 6..7
    val gray = code != null && code >= 3
    return when {
        night -> listOf(Color(0xFF1B2140), Color(0xFF151a30), Color(0xFF2a2238))
        gray -> listOf(Color(0xFF2D3F66), Color(0xFF1F2C4A), Color(0xFF4A3329))
        dusk -> listOf(Color(0xFF3a3f75), Color(0xFF5a3a5a), Color(0xFF7a4a35))
        else -> listOf(Color(0xFF2f5a9a), Color(0xFF244a80), Color(0xFF5a4a3a))
    }
}

@Composable
private fun Weather(d: BriefData) {
    if (d.nowTemp == null && d.max == null) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val perm = ctx.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        Card { Text(if (perm) "Sin clima por ahora (¿sin internet?). Toca ↻ para intentar otra vez." else "Sin clima: da permiso de ubicación aproximada en Ajustes.",
            color = P.dim, fontSize = 14.sp) }
        return
    }
    val fg = Color(0xFFE3ECFF)
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp))
        .background(Brush.linearGradient(sky(d.nowCode ?: d.code, LocalTime.now().hour))).padding(18.dp)) {
        Column {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text("${d.nowTemp ?: d.max}°", color = fg, fontSize = 64.sp, fontWeight = FontWeight.SemiBold,
                        style = TextStyle(letterSpacing = (-2).sp, lineHeight = 64.sp))
                    Text(listOfNotNull(BriefText.sky(d.nowCode ?: d.code)?.replaceFirstChar { it.uppercase() },
                        if (d.max != null && d.min != null) "máx ${d.max}° mín ${d.min}°" else null).joinToString(" · "),
                        color = fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    d.rain?.takeIf { it >= 20 }?.let {
                        Text("Lluvia $it %" + if (it >= 40) ": lleva paraguas" else "", color = fg.copy(alpha = .85f), fontSize = 13.sp)
                    }
                }
                SkyIcon(d.nowCode ?: d.code, LocalTime.now().hour)
            }
            if (d.hours.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                d.hours.forEach { h ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${h.hour} h", color = fg.copy(alpha = .8f), fontSize = 12.sp)
                        Text("${h.temp}°", color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        h.rain?.let { r -> Text("$r %", color = if (r >= 40) P.blue else fg.copy(alpha = .8f), fontSize = 12.sp) }
                    }
                }
            }
            androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                d.aqi?.let { Chip("Aire ${BriefText.aqiLabel(it)} · $it", if (it > 100) P.pink else fg) }
                d.uv?.takeIf { LocalTime.now().hour in 6..17 }?.let { u ->  val v = Math.round(u).toInt(); Chip("UV $v" + when { v >= 8 -> " muy alto"; v >= 6 -> " alto"; else -> "" }, if (v >= 8) P.peach else fg) }
            }
            if (d.sunrise != null && d.sunset != null) Row(Modifier.padding(top = 6.dp)) { Chip("Sale el sol ${d.sunrise} · se mete ${d.sunset}", fg) }
            d.weatherAgeMin?.let { a ->
                Text("Clima de hace " + (if (a < 60) "$a min" else "${a / 60} h") + ": el servicio no respondió. Toca ↻ para intentar.",
                    color = fg.copy(alpha = .75f), fontSize = 11.5.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun SkyIcon(code: Int?, hour: Int) {
    val night = hour < 6 || hour >= 20
    Canvas(Modifier.size(74.dp, 60.dp)) {
        val sun = if (night) Color(0xFFE8E4F5) else Color(0xFFFFCF70)
        drawCircle(sun, radius = 16.dp.toPx(), center = Offset(30.dp.toPx(), 26.dp.toPx()))
        if (night) drawCircle(Color(0xFF2D3F66), radius = 13.dp.toPx(), center = Offset(37.dp.toPx(), 21.dp.toPx()))
        if (code != null && code >= 1) {
            val cloud = if (code >= 51) Color(0xFF9AA8C4) else Color(0xFFC9D6EE)
            drawOval(cloud, topLeft = Offset(16.dp.toPx(), 22.dp.toPx()), size = Size(56.dp.toPx(), 32.dp.toPx()))
            if (code >= 51) for (k in 0..2) drawLine(P.blue, Offset((28 + k * 12).dp.toPx(), 55.dp.toPx()),
                Offset((24 + k * 12).dp.toPx(), 60.dp.toPx()), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun Chip(text: String, color: Color) {
    Text(text, color = color, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = .11f)).padding(horizontal = 11.dp, vertical = 6.dp))
}

@Composable
private fun Agenda(items: List<String>) {
    Card(P.agendaBg) {
        Column {
            Title("Agenda", Icons.Rounded.Event, M3Shapes.Cookie9, P.peach, P.onPeach, P.agendaFg)
            items.take(6).forEach { e ->
                val time = Regex("""^\d{1,2}:\d{2}""").find(e)?.value
                Row(Modifier.padding(top = 9.dp)) {
                    Text(time ?: "Todo el día", color = P.peach, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(if (time != null) 50.dp else 92.dp))
                    Text(if (time != null) e.removePrefix(time).trim() else e, color = P.agendaFg, fontSize = 14.sp)
                }
            }
            if (items.size > 6) Text("y ${items.size - 6} más", color = P.agendaFg.copy(alpha = .7f), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** A card's title with its icon in an Expressive shape (the same look as Movilidad and Ajustes). */
@Composable
private fun Title(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, shape: androidx.compose.ui.graphics.Shape, bg: Color, fg: Color, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ShapeIcon(icon, shape, bg, fg, 30.dp)
        Spacer(Modifier.width(9.dp))
        Text(text, color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

private data class Ring(val name: String, val pct: Int, val color: Color, val note: String, val moving: Boolean = false)

@Composable
private fun Batteries(d: BriefData, refresh: () -> Unit) {
    val ctx = LocalContext.current
    // Tonal: the fuller, the more intense its color; as it empties it fades toward the background (same hue).
    // Low (≤ 20 %) goes pink at full strength, to be seen.
    val low = { p: Int, c: Color ->
        if (p <= 20) P.pink else androidx.compose.ui.graphics.lerp(androidx.compose.ui.graphics.lerp(c, P.bg, .62f), c, (p.coerceIn(0, 100) / 100f))
    }
    val rings = buildList {
        d.watchBat?.let { add(Ring("Reloj", it, low(it, P.violet), if ((d.watchAgeMin ?: 0) > 90) "hace ${(d.watchAgeMin ?: 0) / 60} h" else "")) }
        d.phoneBat?.let { add(Ring("Cel", it, low(it, P.green), if (d.phoneCharging) "cargando" else "", moving = d.phoneCharging)) }
        d.bikePct?.let { add(Ring("Bici", it, low(it, P.peach), d.bikeKm?.let { k -> "~$k km" } ?: "")) }
        d.earBat?.let { add(Ring("Audífonos", it, low(it, P.blue), if ((d.earAgeMin ?: 0) > 30) "hace ${agoText(d.earAgeMin ?: 0)}" else "")) }
    }
    if (rings.isEmpty()) return
    val btOk = ctx.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == android.content.pm.PackageManager.PERMISSION_GRANTED
    val askBt = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    // Fill from empty when the screen opens (springy, like Bevel's battery)
    val anim = remember { Animatable(0f) }
    LaunchedEffect(d) { anim.snapTo(0f); anim.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessVeryLow)) }
    Card {
        Column {
            Title("Pilas", Icons.Rounded.BatteryChargingFull, M3Shapes.Clover, P.green, P.onGreen, P.text)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                // Material 3 Expressive's own wavy progress (not drawn by hand): one ring inside the other.
                // The wave moves only on what's charging.
                Box(Modifier.size(170.dp), contentAlignment = Alignment.Center) {
                    rings.forEachIndexed { i, r ->
                        val sz = 170.dp - 30.dp * i
                        if (sz < 40.dp) return@forEachIndexed
                        CircularWavyProgressIndicator(
                            progress = { r.pct / 100f * anim.value },
                            modifier = Modifier.size(sz),
                            color = r.color,
                            trackColor = r.color.copy(alpha = if (P.dark) .22f else .25f),
                            stroke = Stroke(with(LocalDensity.current) { 6.dp.toPx() }, cap = StrokeCap.Round),
                            trackStroke = Stroke(with(LocalDensity.current) { 2.7.dp.toPx() }, cap = StrokeCap.Round),
                            gapSize = 3.dp,
                            amplitude = { 1f },
                            wavelength = 14.dp,
                            waveSpeed = if (r.moving) 14.dp else 0.dp,
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    rings.forEach { r ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(9.dp).clip(RoundedCornerShape(50)).background(r.color))
                            Spacer(Modifier.width(7.dp))
                            Column {
                                Text("${r.name} ${r.pct} %", color = P.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                if (r.note.isNotEmpty()) Text(r.note, color = P.dim, fontSize = 11.5.sp)
                            }
                        }
                    }
                }
            }
            if (d.earBat == null && !btOk) Text("Ver la pila de tus audífonos →", color = P.blue, fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp).clickable { askBt.launch(android.Manifest.permission.BLUETOOTH_CONNECT) })
        }
    }
}

private fun agoText(min: Long) = when {
    min < 90 -> "$min min"
    min < 48 * 60 -> "${min / 60} h"
    else -> "${min / 1440} días"
}

@Composable
private fun Stat(title: String, value: String, vs: String?, frac: Float, color: Color, modifier: Modifier) {
    Card(modifier = modifier) {
        Column {
            Title(title, if (title.startsWith("Sueño")) Icons.Rounded.Bedtime else Icons.Rounded.DirectionsWalk,
                if (title.startsWith("Sueño")) M3Shapes.Cookie12 else M3Shapes.Sunny, color, OnPastel, P.text)
            Text(value, color = P.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 4.dp))
            Text(vs ?: "sin datos de tu semana", color = P.dim, fontSize = 11.5.sp)
            Bar(frac, color, Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun Bar(frac: Float, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(9.dp)).background(color.copy(alpha = .18f))) {
        Box(Modifier.fillMaxWidth(frac.coerceIn(0.02f, 1f)).height(8.dp).clip(RoundedCornerShape(9.dp)).background(color))
    }
}

@Composable
private fun Money(d: BriefData, changed: () -> Unit) {
    val ctx = LocalContext.current
    var edit by remember { mutableStateOf(false) }
    val m = BriefText::money
    Card(P.moneyBg, modifier = Modifier.clickable { edit = true }) {
        Column {
            Row {
                Column(Modifier.weight(1f)) {
                    Title("Dinero", Icons.Rounded.Payments, M3Shapes.Cookie9, P.green, P.onGreen, P.moneyFg)
                    if (d.limitCents > 0) {
                        val left = d.limitCents - d.spendCents
                        Text(if (left >= 0) "Te quedan ${m(left)}" else "${m(-left)} arriba", color = if (left >= 0) P.moneyFg else P.pink,
                            fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
                        Text("de tus ${m(d.limitCents)} de hoy · semana ${m(d.weekSpendCents)}", color = P.moneyFg.copy(alpha = .8f), fontSize = 13.sp)
                    } else {
                        Text("Hoy ${m(d.spendCents)}", color = P.moneyFg, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
                        Text("semana ${m(d.weekSpendCents)} · toca para poner tu límite del día", color = P.moneyFg.copy(alpha = .8f), fontSize = 13.sp)
                    }
                }
                d.cardCents?.let { c ->
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Tarjeta MI", color = P.moneyFg.copy(alpha = .75f), fontSize = 11.5.sp)
                        Text(m(c.toLong()), color = if (c < 1000) P.pink else P.moneyFg, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("${c / 500} viajes", color = P.moneyFg.copy(alpha = .75f), fontSize = 11.5.sp)
                    }
                }
            }
            if (d.limitCents > 0) Bar(d.spendCents.toFloat() / d.limitCents, if (d.spendCents > d.limitCents) P.pink else P.green, Modifier.padding(top = 10.dp))
            Text("Con los avisos del banco: solo compras, cargos, retiros y envíos.", color = P.moneyFg.copy(alpha = .6f), fontSize = 11.sp,
                modifier = Modifier.padding(top = 8.dp))
        }
    }
    if (edit) {
        var txt by remember { mutableStateOf(if (d.limitCents > 0) (d.limitCents / 100).toString() else "") }
        AlertDialog(
            onDismissRequest = { edit = false },
            title = { Text("Límite de gasto por día") },
            text = {
                OutlinedTextField(txt, { txt = it.filter(Char::isDigit).take(6) }, label = { Text("Pesos (vacío = sin límite)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            },
            confirmButton = { TextButton(onClick = { Brief.setLimit(ctx, (txt.toLongOrNull() ?: 0) * 100); edit = false; changed() }) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { edit = false }) { Text("Cancelar") } },
        )
    }
}

