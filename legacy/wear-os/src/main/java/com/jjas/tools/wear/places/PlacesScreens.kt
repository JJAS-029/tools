package com.jjas.tools.wear.places

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LocalParking
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Work
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.jjas.tools.wear.ui.Tone
import com.jjas.tools.wear.ui.ToolList
import com.jjas.tools.wear.ui.action
import com.jjas.tools.wear.ui.header
import com.jjas.tools.wear.ui.info
import com.jjas.tools.wear.ui.note
import com.jjas.tools.wear.ui.longBuzz

private val ICONS = mapOf(
    "bike" to Icons.Rounded.DirectionsBike,
    "car" to Icons.Rounded.DirectionsCar,
    "koala" to Icons.Rounded.Favorite,
    "work" to Icons.Rounded.Work,
    "park" to Icons.Rounded.LocalParking,
)
private val TEAL = Color(0xFF80D5D0)
private val ARRIVED = Color(0xFFA6F2D1)

/** Location permission: asks once when the screen opens. */
@Composable
private fun rememberLocationPermission(): Boolean {
    val ctx = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = it[Manifest.permission.ACCESS_FINE_LOCATION] == true
    }
    LaunchedEffect(Unit) {
        if (!granted) {
            ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }
    return granted
}

@Composable
fun PlacesScreen(onGo: (Int) -> Unit) {
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val perm = rememberLocationPermission()
    val loc = rememberLocation(perm, precise = false)
    var note by remember { mutableStateOf<String?>(null) }

    fun saveHere(i: Int) {
        val l = loc ?: run {
            note = "Esperando GPS..."
            android.widget.Toast.makeText(ctx, "Aún sin GPS: sal a cielo abierto un momento", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        PlacesRepo.saveHere(i, l)
        note = "${PlacesRepo.places[i].name} guardado"
        longBuzz(ctx)
    }

    ToolList { spec ->
        header(spec, "Lugares")
        info(spec,
            note ?: when {
                !perm -> "Sin permiso de ubicación"
                loc == null -> "Buscando GPS..."
                else -> "GPS listo · ±${loc.accuracy.toInt()} m"
            },
            "Mantén un lugar para guardarlo aquí")
        if (!perm) action(spec, "Dar permiso de ubicación", "Si no aparece, actívalo en Ajustes", Icons.Rounded.MyLocation,
            Tone.FILLED) { com.jjas.tools.wear.ui.openAppSettings(ctx) }
        PlacesRepo.places.forEachIndexed { i, p ->
            val sub = when {
                !p.saved -> "Toca para guardar aquí"
                loc != null -> {
                    val d = haversineM(loc.latitude, loc.longitude, p.lat, p.lon)
                    "${fmtDist(d)} · ${cardinalShort(bearingDeg(loc.latitude, loc.longitude, p.lat, p.lon))}"
                }
                else -> "Guardado"
            }
            action(spec, p.name, sub, ICONS[p.id] ?: Icons.Rounded.MyLocation,
                if (p.saved) Tone.TONAL else Tone.VARIANT,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    saveHere(i)
                },
            ) {
                if (p.saved) {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onGo(i)
                } else {
                    saveHere(i)
                }
            }
        }
    }
}

/** Arrow toward the saved place, distance and arrival buzz. */
@Composable
fun PlaceGoScreen(idx: Int) {
    val ctx = LocalContext.current
    val perm = rememberLocationPermission()
    val loc = rememberLocation(perm)
    val p = PlacesRepo.places.getOrNull(idx)
    val dist = if (p == null) null else loc?.let { haversineM(it.latitude, it.longitude, p.lat, p.lon) }
    val arrived = dist != null && dist <= ARRIVED_M
    // Once you arrived the arrow isn't shown: turn the compass off.
    val heading = rememberHeading(loc, enabled = !arrived)
    if (p == null) return

    val brg = loc?.let { bearingDeg(it.latitude, it.longitude, p.lat, p.lon) }

    var buzzed by remember { mutableStateOf(false) }
    LaunchedEffect(arrived) {
        if (arrived && !buzzed) { buzzed = true; longBuzz(ctx) }
    }

    // Arrow turn: relative to where you face if there's a compass; keeps the
    // cumulative angle so it never spins the long way around 0°/360°.
    val target = if (brg == null) 0f else if (heading >= 0) brg - heading else brg.toFloat()
    val acc = remember { floatArrayOf(target) }
    acc[0] += angleDelta(acc[0], target)
    val shown by animateFloatAsState(acc[0], label = "arrow")
    val dial by animateColorAsState(if (arrived) ARRIVED else TEAL, label = "dial")

    ToolList { spec ->
        header(spec, p.name)
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(120.dp).background(dial.copy(alpha = 0.16f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (arrived) Icons.Rounded.Check else Icons.Rounded.Navigation,
                        contentDescription = null,
                        tint = dial,
                        modifier = Modifier.size(72.dp).rotate(if (arrived) 0f else shown),
                    )
                }
                Text(
                    when {
                        !perm -> "Sin permiso"
                        dist == null -> "Buscando GPS..."
                        arrived -> "¡Llegaste!"
                        else -> fmtDist(dist)
                    },
                    style = MaterialTheme.typography.displaySmall,
                    color = dial,
                )
                Text(
                    when {
                        brg == null -> "Sal a cielo abierto"
                        arrived -> fmtDist(dist)
                        else -> cardinalLong(brg) + if (heading >= 0) " · brújula" else ""
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        action(spec, "Cómo llegar", "Abre Google Maps a pie", Icons.Rounded.Map, Tone.FILLED) {
            val uri = Uri.parse("google.navigation:q=${p.lat},${p.lon}&mode=w")
            runCatching {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage("com.google.android.apps.maps")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure {
                android.widget.Toast.makeText(ctx, "Instala Google Maps en el reloj para navegar", android.widget.Toast.LENGTH_LONG).show()
            }
        }
        action(spec, "Actualizar aquí", "Mantén presionado · sobrescribe el punto", Icons.Rounded.MyLocation,
            Tone.VARIANT, enabled = loc != null,
            onLongClick = {
                loc?.let {
                    PlacesRepo.saveHere(idx, it)
                    longBuzz(ctx)
                    android.widget.Toast.makeText(ctx, "Ubicación actualizada", android.widget.Toast.LENGTH_SHORT).show()
                }
            }) { android.widget.Toast.makeText(ctx, "Mantén presionado para actualizar", android.widget.Toast.LENGTH_SHORT).show() }
        note("Consejo: la flecha apunta según hacia dónde ves el reloj")
    }
}
