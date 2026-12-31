package com.jjas.tools.wear.battery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.Work
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Picker
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.rememberPickerState
import com.jjas.tools.wear.ui.Tone
import com.jjas.tools.wear.ui.ToolList
import com.jjas.tools.wear.ui.WavyRing
import com.jjas.tools.wear.ui.action
import com.jjas.tools.wear.ui.header
import com.jjas.tools.wear.ui.info
import com.jjas.tools.wear.ui.note
import com.jjas.tools.wear.ui.longBuzz

private val TRACK = Color(0xFF2F2A35)
// Way to work, way back home, Casa Koala, errands: one icon per idea.
private val USE_ICONS = listOf(Icons.Rounded.Work, Icons.Rounded.Home, Icons.Rounded.Pets, Icons.Rounded.ShoppingBag)

private fun now() = System.currentTimeMillis()

/** Ring with the big value in the middle. */
@Composable
private fun RingBlock(modifier: Modifier, pct: Int, big: String, small: String) {
    Box(modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
        WavyRing(pct, Color(levelColor(pct)), TRACK, Modifier.size(150.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(big, style = MaterialTheme.typography.displayMedium)
            Text(small, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Summary of both batteries; tap to open each one. */
@Composable
fun BatteriesScreen(onBike: () -> Unit, onWatch: () -> Unit) {
    val ctx = LocalContext.current
    val t = now()
    val bs = bikeState(BattRepo.bike, t)
    var lvl by remember { mutableStateOf(BattRepo.readBattery(ctx).first) }
    com.jjas.tools.wear.ui.WhileVisible { lvl = BattRepo.readBattery(ctx).first }
    val ws = watchState(BattRepo.watch, lvl, t)
    ToolList { spec ->
        header(spec, "Baterías")
        action(spec, "Bici",
            if (bs.charged) "${bs.pct}% · " + (if (bs.etaTs > 0) fmtWhen(bs.etaTs, t) else "${fmtKm(bs.remaining)} km")
            else "Sin carga aún",
            Icons.Rounded.DirectionsBike, onClick = onBike)
        action(spec, "Reloj",
            "$lvl% · " + (if (ws.etaTs > 0) fmtWhen(ws.etaTs, t) else "midiendo"),
            Icons.Rounded.Watch, onClick = onWatch)
    }
}

@Composable
fun BikeScreen(onEdit: (Int) -> Unit, onRide: () -> Unit, onKit: () -> Unit) {
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val b = BattRepo.bike
    val t = now()
    val s = bikeState(b, t)

    ToolList { spec ->
        item {
            RingBlock(
                Modifier,
                if (s.charged) s.pct else 0,
                if (s.charged) "${s.pct}%" else "--",
                if (s.charged) "${fmtKm(s.remaining)} km" else "${b.rangeKm} km",
            )
        }
        if (!s.charged) {
            info(spec, "Sin carga", "Mantén «Cargué 100%» al cargarla")
        } else {
            info(spec,
                if (s.etaTs > 0) fmtWhen(s.etaTs, t) else "Calculando",
                if (s.daily > 0) "Cargar · ${fmtKm(s.daily)} km/día" else "Cuándo cargar")
            info(spec, "Hace ${fmtDur(s.sinceMs)}", "Carga · ${fmtKm(s.used)} km usados")
        }
        // Measured with GPS: the real km are logged at the end (the fixed uses below stay as a quick option).
        action(spec, if (Ride.live.active) "Rodada en curso" else "Empezar rodada",
            if (Ride.live.active) "${fmtKm(Ride.live.meters / 1000)} km · toca para verla" else "Mide los km con el GPS",
            Icons.Rounded.DirectionsBike, Tone.FILLED) { onRide() }
        action(spec, "Bici Kit", "Mantenimiento y checklist", Icons.Rounded.Build, Tone.TONAL) { onKit() }
        b.uses.forEachIndexed { i, u ->
            val left = s.left[i]
            action(spec, u.n,
                "${fmtKm(u.km)} km" + if (s.charged) " · $left ${if (left == 1) "viaje" else "viajes"}" else "",
                USE_ICONS.getOrNull(i),
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onEdit(i)
                },
            ) {
                BattRepo.updateBike { bikeAddTrip(it, i, now()) }
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                if (bikeState(BattRepo.bike, now()).pct <= 20) longBuzz(ctx)
            }
        }
        action(spec, "Deshacer",
            b.trips.lastOrNull()?.let { "Quitar ${fmtKm(it.km)} km" } ?: "Nada que quitar",
            Icons.AutoMirrored.Rounded.Undo, Tone.VARIANT, enabled = b.trips.isNotEmpty()) {
            BattRepo.updateBike { bikeUndo(it) }
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        }
        // Resets the trips: hold to confirm (a stray tap while scrolling used to wipe them).
        action(spec, "Cargué 100%", "Mantén presionado · reinicia la cuenta", Icons.Rounded.BatteryChargingFull, Tone.VARIANT,
            onLongClick = {
                BattRepo.updateBike { bikeCharge(it, now()) }
                longBuzz(ctx)
            }) { android.widget.Toast.makeText(ctx, "Mantén presionado para reiniciar la carga", android.widget.Toast.LENGTH_SHORT).show() }
        action(spec, "Autonomía", "${b.rangeKm} km por carga", Icons.Rounded.Tune, Tone.VARIANT) {
            onEdit(-1)
        }
        note("Consejo: mantén un viaje para editar sus km")
    }
}

@Composable
fun WatchBatScreen() {
    val ctx = LocalContext.current
    var reading by remember { mutableStateOf(BattRepo.readBattery(ctx)) }
    com.jjas.tools.wear.ui.WhileVisible { reading = BattRepo.readBattery(ctx) }
    LaunchedEffect(Unit) {
        val (lvl, charging) = reading
        // Opened while charging at 100%: record the charge on its own.
        if (charging && lvl >= 99) BattRepo.updateWatch { watchCharge(it, lvl, now()) }
    }
    val (lvl, charging) = reading
    val w = BattRepo.watch
    val t = now()
    val s = watchState(w, lvl, t)

    ToolList { spec ->
        item {
            RingBlock(
                Modifier, lvl, "$lvl%",
                when {
                    charging -> "Cargando"
                    s.hoursLeft > 0 -> "≈ " + fmtDur((s.hoursLeft * HOUR).toLong())
                    else -> "Sin dato"
                },
            )
        }
        if (!s.charged) {
            info(spec, "Sin carga", "Mantén «Lo cargué» al quitarlo del cargador")
        } else {
            info(spec, if (s.etaTs > 0) fmtWhen(s.etaTs, t) else "Midiendo",
                if (s.etaTs > 0) "Se acaba la batería" else "Faltan ~2 h de datos")
            if (s.rate > 0) {
                info(spec, "~${s.rate} %/h", if (s.measured) "Consumo actual" else "Cargas anteriores")
            }
            info(spec, "Hace ${fmtDur(s.sinceMs)}", "Carga · desde ${w.chargeLevel}%")
        }
        action(spec, "Lo cargué", "Mantén presionado · marca la carga", Icons.Rounded.BatteryChargingFull, Tone.VARIANT,
            onLongClick = {
                reading = BattRepo.readBattery(ctx)
                BattRepo.updateWatch { watchCharge(it, reading.first, now()) }
                longBuzz(ctx)
            }) { android.widget.Toast.makeText(ctx, "Mantén presionado para marcar la carga", android.widget.Toast.LENGTH_SHORT).show() }
        note("Consejo: ábrela al quitar el reloj del cargador")
    }
}

/** Km of a use (idx 0..2) or the range per charge (idx -1), turned with the crown. */
@Composable
fun EditKmScreen(onDone: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val idx = BattRepo.editIdx
    val b = BattRepo.bike
    val isRange = idx < 0
    // In tenths for routes (6.4 km), whole km for the range.
    val step = if (isRange) 1.0 else 0.1
    val min = if (isRange) 10 else 5 // 10 km / 0.5 km
    val max = if (isRange) 150 else 600 // 150 km / 60 km
    val curUnits = if (isRange) b.rangeKm else Math.round((b.uses.getOrNull(idx)?.km ?: 1.0) / step).toInt()
    val cur = curUnits.coerceIn(min, max)
    val label = if (isRange) "Autonomía" else b.uses.getOrNull(idx)?.n ?: ""
    fun kmOf(i: Int) = Math.round((min + i) * step * 10) / 10.0
    val state = rememberPickerState(initialNumberOfOptions = max - min + 1, initiallySelectedIndex = cur - min)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    ScreenScaffold {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            Picker(
                state = state,
                contentDescription = { "${fmtKm(kmOf(state.selectedOptionIndex))} km" },
                modifier = Modifier.size(width = 140.dp, height = 110.dp).focusRequester(focus),
            ) { i ->
                Text("${fmtKm(kmOf(i))} km", style = MaterialTheme.typography.displaySmall)
            }
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = {
                    val v = kmOf(state.selectedOptionIndex)
                    BattRepo.updateBike { bk ->
                        if (isRange) bk.copy(rangeKm = v.toInt())
                        else bk.copy(uses = bk.uses.mapIndexed { i, u -> if (i == idx) u.copy(km = v) else u })
                    }
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onDone()
                },
                icon = { Icon(Icons.Rounded.Check, contentDescription = null) },
                label = { Text("Listo") },
            )
        }
    }
}
