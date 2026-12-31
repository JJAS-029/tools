package com.jjas.tools.wear.metro

import android.app.RemoteInput
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material.icons.rounded.TripOrigin
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Picker
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.material3.rememberPickerState
import androidx.wear.input.RemoteInputIntentHelper
import com.jjas.tools.wear.ui.Tone
import com.jjas.tools.wear.ui.ToolList
import com.jjas.tools.wear.ui.WavyRing
import com.jjas.tools.wear.ui.action
import com.jjas.tools.wear.ui.header
import com.jjas.tools.wear.ui.info
import com.jjas.tools.wear.ui.note
import com.jjas.tools.wear.ui.longBuzz

private fun color(id: String) = Color(line(id)?.color ?: 0xFF888888)

/** A button in the line's own color. */
private fun TransformingLazyColumnScope.lineButton(
    spec: TransformationSpec, ln: Line, label: String, sub: String?, onClick: () -> Unit,
) = item {
    Button(
        onClick = onClick,
        colors = Color(ln.color).let { bg ->
            // Readable on every line color: dark text on light lines, white on dark ones.
            val fg = if (bg.luminance() > 0.4f) Color.Black else Color.White
            ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg, secondaryContentColor = fg.copy(alpha = 0.8f), iconColor = fg)
        },
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
        transformation = SurfaceTransformation(spec),
        icon = { Icon(Icons.Rounded.Train, contentDescription = null) },
        secondaryLabel = sub?.let { { Text(it) } },
        label = { Text(label) },
    )
}

/** A route leg: the line's color as a stripe, text only (not a button: nothing to tap). */
private fun TransformingLazyColumnScope.lineInfo(spec: TransformationSpec, ln: Line, title: String, sub: String) = item {
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 6.dp, height = 40.dp).background(Color(ln.color), androidx.compose.foundation.shape.RoundedCornerShape(3.dp)))
        Spacer(Modifier.size(10.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Color(ln.color))
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun routeSub(r: Route) = "≈ ${r.minutes} min · ${r.stops} est." + if (r.transfers > 0) " · ${r.transfers} transb." else ""

/** Home: favorites, origin/destination, your balance. */
@Composable
fun MetroScreen(onPick: (String) -> Unit, onRoute: () -> Unit, onTrip: () -> Unit, onCard: () -> Unit) {
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { MetroRepo.init(ctx) }
    val open: (Pair<String, String>) -> Unit = { (a, b) -> MetroRepo.from = a; MetroRepo.to = b; onRoute() }
    ToolList { spec ->
        header(spec, "Metro CDMX")
        MetroRepo.trip?.let { r ->
            val left = stopsOf(r).size - MetroRepo.tripPos
            action(spec, "Viaje en curso", "A ${r.to} · faltan $left", Icons.Rounded.PlayArrow, Tone.FILLED) { onTrip() }
        }
        MetroRepo.favorites.forEachIndexed { i, f ->
            val r = findRoute(f.first, f.second)
            action(spec, "${f.first} → ${f.second}", r?.let { routeSub(it) }, Icons.Rounded.Star, Tone.TONAL,
                onLongClick = {
                    MetroRepo.removeFavorite(i); longBuzz(ctx)
                    Toast.makeText(ctx, "Favorito borrado", Toast.LENGTH_SHORT).show()
                }) { open(f) }
        }
        MetroRepo.last?.takeIf { it !in MetroRepo.favorites }?.let { l ->
            action(spec, "Repetir: ${l.first} → ${l.second}", null, Icons.Rounded.Route, Tone.VARIANT) { open(l) }
        }
        action(spec, "Origen", MetroRepo.from ?: "Elige estación", Icons.Rounded.TripOrigin, Tone.TONAL) { onPick("from") }
        action(spec, "Destino", MetroRepo.to ?: "Elige estación", Icons.Rounded.Flag, Tone.TONAL) { onPick("to") }
        if (MetroRepo.from != null && MetroRepo.to != null) {
            action(spec, "Ver ruta", "${MetroRepo.from} → ${MetroRepo.to}", Icons.Rounded.Route, Tone.FILLED) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm); onRoute()
            }
        }
        val b = MetroRepo.balance
        action(spec, "Tarjeta MI", if (b < 0) "Acerca la tarjeta al teléfono" else "${money(b)} · ${plural(tripsLeft(b), "viaje", "viajes")} de Metro",
            Icons.Rounded.CreditCard, Tone.VARIANT) { onCard() }
        if (MetroRepo.favorites.isNotEmpty()) note("Consejo: mantén un favorito para borrarlo")
    }
}

/** Step 1 of picking a station: the line (in its color). */
@Composable
fun MetroPickLineScreen(slot: String, onLine: (String) -> Unit) {
    ToolList { spec ->
        header(spec, if (slot == "from") "Origen: línea" else "Destino: línea")
        LINES.forEach { ln -> lineButton(spec, ln, ln.name, ln.ends) { onLine(ln.id) } }
    }
}

/** Step 2: the station, with the crown. */
@Composable
fun MetroPickStationScreen(slot: String, lineId: String, onDone: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val ln = line(lineId) ?: return
    val current = if (slot == "from") MetroRepo.from else MetroRepo.to
    // Not circular: a line has two ends (Universidad never shows up above Indios Verdes).
    val state = rememberPickerState(initialNumberOfOptions = ln.stations.size,
        initiallySelectedIndex = ln.stations.indexOf(current).coerceAtLeast(0), shouldRepeatOptions = false)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    ScreenScaffold {
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(ln.name, style = MaterialTheme.typography.titleMedium, color = Color(ln.color))
            Picker(
                state = state,
                contentDescription = { ln.stations[state.selectedOptionIndex] },
                modifier = Modifier.size(width = 190.dp, height = 110.dp).focusRequester(focus),
            ) { i ->
                // The one you're about to pick, in the line's color; the rest, gray.
                val sel = i == state.selectedOptionIndex
                Text(ln.stations[i], style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 2,
                    color = if (sel) Color(ln.color) else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(6.dp))
            Button(onClick = {
                val st = ln.stations[state.selectedOptionIndex]
                if (slot == "from") MetroRepo.from = st else MetroRepo.to = st
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onDone()
            }, label = { Text("Elegir", maxLines = 1) })
        }
    }
}

/** The route: legs in their colors, transfers, time; start (charges $5) or save as favorite. */
@Composable
fun MetroRouteScreen(onStart: () -> Unit) {
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { MetroRepo.init(ctx) }
    val a = MetroRepo.from; val b = MetroRepo.to
    val r = if (a != null && b != null) findRoute(a, b) else null
    ToolList { spec ->
        if (r == null) { info(spec, "Elige origen y destino distintos", ""); return@ToolList }
        header(spec, "${r.from} → ${r.to}")
        r.legs.forEachIndexed { i, leg ->
            if (i > 0) info(spec, "Transbordo en ${leg.from}", "A la ${line(leg.line)?.name}")
            lineInfo(spec, line(leg.line)!!, "${line(leg.line)!!.name} dir. ${leg.toward}",
                "${plural(leg.stops, "estación", "estaciones")} · hasta ${leg.to}")
        }
        info(spec, "≈ ${r.minutes} min", "${r.stops} estaciones" + if (r.transfers > 0) " · ${plural(r.transfers, "transbordo", "transbordos")}" else "")
        val bal = MetroRepo.balance
        action(spec, "Empezar viaje", when {
                bal < 0 -> "Avisa al bajar"
                !canPay(bal) -> "Saldo insuficiente (${money(bal)}): recarga · no se cobra"
                else -> "Cobra ${money(Fare.METRO.cents)} · quedan ${money(bal - Fare.METRO.cents)}"
            },
            Icons.Rounded.PlayArrow, Tone.FILLED) {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            if (MetroRepo.startTrip(r, System.currentTimeMillis()))
                Toast.makeText(ctx, "Te alcanza para menos de 2 viajes: recarga la tarjeta", Toast.LENGTH_LONG).show()
            onStart()
        }
        if (!MetroRepo.isFavorite(r.from, r.to)) {
            action(spec, "Guardar favorito", if (MetroRepo.favorites.size >= 3) "Reemplaza al más viejo" else null,
                Icons.Rounded.StarBorder, Tone.VARIANT) {
                MetroRepo.addFavorite(r.from, r.to)
                Toast.makeText(ctx, "Favorito guardado", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

/** During the trip: next station, how many are left, a big «Llegué a la siguiente». */
@Composable
fun MetroTripScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { MetroRepo.init(ctx) }
    val r = MetroRepo.trip
    ToolList { spec ->
        if (r == null) { info(spec, "Sin viaje en curso", "Elige una ruta"); return@ToolList }
        val stops = stopsOf(r)
        val pos = MetroRepo.tripPos
        val next = stops.getOrNull(pos)
        val left = stops.size - pos
        item {
            Box(Modifier.fillMaxWidth().height(78.dp), contentAlignment = Alignment.Center) {
                WavyRing(pct = pos * 100 / stops.size.coerceAtLeast(1), color = color(next?.line ?: r.legs.last().line),
                    track = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.size(76.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (next == null) "¡Llegaste!" else "Faltan $left", style = MaterialTheme.typography.titleMedium)
                    Text(r.to, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1)
                }
            }
        }
        if (next != null) {
            // Always the line AND its direction (which platform), also after a transfer (#8).
            val leg = legAt(r, pos)
            info(spec, "Siguiente: ${next.station}", "${line(leg.line)?.name} · dir. ${leg.toward}" +
                if (next.transferHere) " · transbordo aquí" else "")
            action(spec, "Llegué a la siguiente", if (left == 1) "Es tu estación" else "Toca al llegar a ${next.station}",
                Icons.Rounded.Train, Tone.FILLED) {
                val reached = MetroRepo.advance(System.currentTimeMillis()) ?: return@action
                val nowLeft = stops.size - MetroRepo.tripPos
                // The transfer first: «bajas en la siguiente» must never hide «cambia de línea» (#4).
                val change = if (reached.transferHere) legAt(r, MetroRepo.tripPos).let { "Cambia a la ${line(it.line)?.name} dir. ${it.toward}" } else null
                when {
                    nowLeft == 0 -> { longBuzz(ctx); Toast.makeText(ctx, "Llegaste a ${reached.station}", Toast.LENGTH_SHORT).show() }
                    nowLeft == 1 -> { longBuzz(ctx); Toast.makeText(ctx, listOfNotNull(change, "Bajas en la siguiente: ${stops.last().station}").joinToString(" · "), Toast.LENGTH_LONG).show() }
                    change != null -> { longBuzz(ctx); Toast.makeText(ctx, change, Toast.LENGTH_LONG).show() }
                    else -> haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                }
            }
        }
        if (pos > 0) action(spec, "Me equivoqué: una atrás", "Vuelve a ${stops[pos - 1].station}", Icons.Rounded.Undo, Tone.VARIANT) {
            MetroRepo.stepBack(System.currentTimeMillis())
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        }
        action(spec, if (next == null) "Terminar" else "Terminar viaje", if (next == null) null else "Mantén presionado",
            Icons.Rounded.Stop, if (next == null) Tone.FILLED else Tone.VARIANT,
            onLongClick = { MetroRepo.finishTrip(); longBuzz(ctx); onDone() }) {
            if (next == null) { MetroRepo.finishTrip(); onDone() }
            else Toast.makeText(ctx, "Mantén presionado para terminar", Toast.LENGTH_SHORT).show()
        }
        if (MetroRepo.exactAlarms()) info(spec, "Aviso al bajar", "Vibra una estación antes: al tocar o por tiempo")
        else action(spec, "Aviso por tiempo aproximado", "Activa «alarmas exactas» para que llegue a tiempo", Icons.Rounded.Edit, Tone.FILLED) {
            com.jjas.tools.wear.ui.openAppSettings(ctx)
        }
    }
}

private const val KEY_BAL = "bal"

/** Tarjeta MI: the balance (from the card, through the phone), manual charges and undo. */
@Composable
fun MetroCardScreen() {
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { MetroRepo.init(ctx) }
    val typed = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val t = res.data?.let { RemoteInput.getResultsFromIntent(it) }?.getCharSequence(KEY_BAL)?.toString() ?: return@rememberLauncherForActivityResult
        val pesos = Regex("""\d+(?:[.,]\d{1,2})?""").find(t)?.value?.replace(',', '.')?.toDoubleOrNull()
            ?: run { Toast.makeText(ctx, "No entendí el número: escríbelo con cifras, por ejemplo 45.50", Toast.LENGTH_LONG).show(); return@rememberLauncherForActivityResult }
        MetroRepo.setManual(Math.round(pesos * 100).toInt())
        Toast.makeText(ctx, "Saldo: ${money(MetroRepo.balance)}", Toast.LENGTH_SHORT).show()
    }
    val charge: (Fare) -> Unit = { f ->
        if (!canPay(MetroRepo.balance, f)) Toast.makeText(ctx, "Saldo insuficiente para ${f.label}: recarga", Toast.LENGTH_LONG).show()
        else {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            if (MetroRepo.charge(f)) Toast.makeText(ctx, "Te alcanza para menos de 2 viajes: recarga", Toast.LENGTH_LONG).show()
        }
    }
    ToolList { spec ->
        header(spec, "Tarjeta MI")
        val b = MetroRepo.balance
        val ts = MetroRepo.balanceReadTs
        info(spec, if (b < 0) "Sin saldo" else money(b),
            when {
                b < 0 -> "Acerca la tarjeta al teléfono con JJAS Tools abierta"
                ts > 0 -> "${plural(tripsLeft(b), "viaje", "viajes")} de Metro · leída ${ago(ts)}"
                else -> "${plural(tripsLeft(b), "viaje", "viajes")} de Metro · escrito a mano"
            })
        if (b >= 0) {
            action(spec, "Cobrar Metro", "−${money(Fare.METRO.cents)}", Icons.Rounded.Train, Tone.TONAL) { charge(Fare.METRO) }
            action(spec, "Cobrar Metrobús", "−${money(Fare.METROBUS.cents)}", Icons.Rounded.DirectionsBus, Tone.TONAL) { charge(Fare.METROBUS) }
            if (MetroRepo.lastCharge > 0) action(spec, "Deshacer último cobro", "+${money(MetroRepo.lastCharge)}",
                Icons.Rounded.Undo, Tone.VARIANT) { MetroRepo.undoCharge() }
        }
        header(spec, "Recargué")
        listOf(2000, 5000, 10000).forEach { c ->
            action(spec, "+${money(c)}", null, Icons.Rounded.CreditCard, Tone.VARIANT) {
                MetroRepo.recharge(c)
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                Toast.makeText(ctx, "Saldo: ${money(MetroRepo.balance)}", Toast.LENGTH_SHORT).show()
            }
        }
        action(spec, "Escribir saldo", "Si no tienes el teléfono a la mano", Icons.Rounded.Edit, Tone.VARIANT) {
            val ri = RemoteInput.Builder(KEY_BAL).setLabel("Saldo en pesos").build()
            typed.launch(RemoteInputIntentHelper.createActionRemoteInputIntent().also { RemoteInputIntentHelper.putRemoteInputsExtra(it, listOf(ri)) })
        }
        info(spec, "Saldo real", "Al recargar, acerca la tarjeta al teléfono: corrige el saldo aquí")
    }
}

private fun ago(ts: Long): String {
    val m = (System.currentTimeMillis() - ts) / 60_000
    return when {
        m < 1 -> "ahora"
        m < 60 -> "hace $m min"
        m < 24 * 60 -> "hace ${m / 60} h"
        else -> "hace ${m / (24 * 60)} días"
    }
}
