package com.jjas.tools.wear.koala

import android.Manifest
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.jjas.tools.wear.R
import com.jjas.tools.wear.battery.BattRepo
import com.jjas.tools.wear.ui.Tone
import com.jjas.tools.wear.ui.ToolList
import com.jjas.tools.wear.ui.action
import com.jjas.tools.wear.ui.info
import com.jjas.tools.wear.ui.longBuzz
import kotlinx.coroutines.delay

private val FOOD = Color(0xFF5BC46A)
private val MOOD = Color(0xFFFFB0CD)
private val ENERGY = Color(0xFFFFD27A)

@Composable
fun KoalaScreen() {
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var steps by remember { mutableLongStateOf(-1L) }
    var hasPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACTIVITY_RECOGNITION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var note by remember { mutableStateOf<String?>(null) }
    val askPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasPerm = it }

    // On open: time passes, and new bike trips cheer it up.
    LaunchedEffect(Unit) {
        KoalaRepo.update { tickKoala(it, System.currentTimeMillis()) }
        val (k, trips) = syncBikeTrips(KoalaRepo.koala, BattRepo.bike.totalTrips)
        KoalaRepo.update { k }
        if (trips > 0) note = "¡Feliz por tu bici!"
        if (!hasPerm) askPerm.launch(Manifest.permission.ACTIVITY_RECOGNITION)
        while (true) { // keeps the needs moving while it's open
            delay(60_000)
            KoalaRepo.update { tickKoala(it, System.currentTimeMillis()) }
        }
    }

    // Watch step counter (steps since the last reboot).
    DisposableEffect(hasPerm) {
        val sm = ctx.getSystemService(SensorManager::class.java)
        val sensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                steps = e.values[0].toLong()
                val (k, gained) = syncSteps(KoalaRepo.koala, steps)
                KoalaRepo.update { k }
                if (gained > 0) {
                    note = "+$gained ${if (gained == 1) "hoja" else "hojas"} por caminar"
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (hasPerm && sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        onDispose { sm.unregisterListener(listener) }
    }

    // Two-frame animation.
    var frame by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) { delay(750); frame = 1 - frame }
    }

    val k = KoalaRepo.koala
    val mood = koalaMood(k)
    val sprite = when (mood.pose) {
        Pose.SLEEP -> if (frame == 0) R.drawable.ko_sleep_0 else R.drawable.ko_sleep_1
        Pose.SAD -> R.drawable.ko_sad
        Pose.HAPPY -> if (frame == 0) R.drawable.ko_happy_0 else R.drawable.ko_happy_1
        Pose.IDLE -> if (frame == 0) R.drawable.ko_idle_0 else R.drawable.ko_idle_1
    }

    ToolList { spec ->
        item {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Pixel art: scaled without smoothing so it stays crisp. Tap = pet it.
                Image(
                    bitmap = ImageBitmap.imageResource(sprite),
                    contentDescription = "Koala",
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.size(130.dp).clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        KoalaRepo.update { actPet(it) }
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    },
                )
                Text(note ?: mood.text, style = MaterialTheme.typography.titleMedium)
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Bar("Comida", k.food, FOOD, Modifier.weight(1f))
                Bar("Ánimo", k.mood, MOOD, Modifier.weight(1f))
                Bar("Energía", k.energy, ENERGY, Modifier.weight(1f))
            }
        }
        info(spec, "${k.leaves} ${if (k.leaves == 1) "hoja" else "hojas"} de eucalipto",
            when {
                !hasPerm -> "Sin permiso de pasos"
                steps < 0 -> "Camina para ganar hojas"
                else -> "Otra hoja en ${stepsToNextLeaf(k, steps)} pasos"
            })
        action(spec, "Comer", if (k.leaves > 0) "Usa 1 hoja · +25 comida" else "+25 comida",
            Icons.Rounded.Eco, Tone.TONAL) {
            KoalaRepo.update { actFeed(tickKoala(it, System.currentTimeMillis())) }
            note = null
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        }
        action(spec, "Jugar", "+25 ánimo · −10 energía", Icons.Rounded.SportsEsports, Tone.TONAL) {
            KoalaRepo.update { actPlay(tickKoala(it, System.currentTimeMillis())) }
            note = null
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        }
        action(spec, "Mimar", "+15 ánimo · o toca al koala", Icons.Rounded.Favorite, Tone.TONAL) {
            KoalaRepo.update { actPet(tickKoala(it, System.currentTimeMillis())) }
            note = null
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        }
        action(spec,
            if (k.sleeping) "Despertar" else "Dormir",
            if (k.sleeping) "Recargando energía" else "Recarga energía",
            if (k.sleeping) Icons.Rounded.WbSunny else Icons.Rounded.Bedtime, Tone.VARIANT) {
            KoalaRepo.update { actToggleSleep(tickKoala(it, System.currentTimeMillis())) }
            note = null
            longBuzz(ctx)
        }
        info(spec, "Tip", "Cada viaje en Baterías lo pone feliz")
    }
}

@Composable
private fun Bar(label: String, value: Int, color: Color, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false,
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
