package com.jjas.tools.wear.battery

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.core.content.ContextCompat
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.jjas.tools.wear.ui.Tone
import com.jjas.tools.wear.ui.WhileVisible
import com.jjas.tools.wear.ui.ToolList
import com.jjas.tools.wear.ui.action
import com.jjas.tools.wear.ui.info
import kotlinx.coroutines.delay

/** «Rodada»: live km, speed and time; at the end the km go to Baterías. */
@Composable
fun RideScreen() {
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // The time shows minutes: refresh every 10 s, only while riding and the screen is on.
    WhileVisible(Ride.live.active) {
        while (Ride.live.active) { now = System.currentTimeMillis(); delay(10_000) }
    }
    val needed = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACTIVITY_RECOGNITION)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.all { it }) RideService.start(ctx)
    }
    var bgTick by remember { mutableLongStateOf(0L) } // redraw after the permission answer
    val askBg = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        bgTick = System.currentTimeMillis()
    }
    val l = Ride.live
    val s = bikeState(BattRepo.bike, now)

    ToolList { spec ->
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (l.active) fmtKm(l.meters / 1000) else "—", style = MaterialTheme.typography.displayLarge)
                Text("km", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (l.active) {
            info(spec, "${"%.0f".format(l.speedMs * 3.6)} km/h",
                "${fmtDur(now - l.startTs)}${if (!l.gps && l.meters == 0.0) " · buscando GPS…" else ""}")
            action(spec, "Terminar", "Los km se descuentan de la bici", Icons.Rounded.Stop, Tone.FILLED) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                RideService.stop(ctx)
            }
        } else {
            if (Ride.lastKm >= 0) info(spec,
                if (Ride.lastKm >= MIN_RIDE_KM) "Registré ${fmtKm(Ride.lastKm)} km" else "Muy corta: no la registré",
                "Bici al ${s.pct}% · ${fmtKm(s.remaining)} km")
            action(spec, "Empezar rodada", "Mide con el GPS del reloj", Icons.Rounded.DirectionsBike, Tone.FILLED) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                if (needed.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }) {
                    RideService.start(ctx)
                } else ask.launch(needed)
            }
            if (bgTick >= 0 && ShadowRide.canRun(ctx)) {
                info(spec, "Automático activado", "Si empiezas bici en Samsung Health, el reloj mide los km y los descuenta")
            } else {
                action(spec, "Activar automático", "Ubicación «todo el tiempo»: para medir las rutas de Samsung Health",
                    Icons.Rounded.MyLocation, Tone.TONAL) {
                    if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) !=
                        PackageManager.PERMISSION_GRANTED
                    ) ask.launch(needed)
                    else askBg.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                }
            }
        }
    }
}
