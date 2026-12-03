package com.jjas.tools.wear.koala

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.jjas.tools.wear.desk.DeskRepo
import com.jjas.tools.wear.desk.fmtSpan
import com.jjas.tools.wear.ui.Tone
import com.jjas.tools.wear.ui.ToolList
import com.jjas.tools.wear.ui.action
import com.jjas.tools.wear.ui.header
import com.jjas.tools.wear.ui.info
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToInt

private val FOOD = Color(0xFF5BC46A)
private val MOOD = Color(0xFFFFB0CD)
private val ENERGY = Color(0xFFFFD27A)
private val GOALS = listOf(6000, 8000, 10000, 12000)

@Composable
fun KoalaScreen() {
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var hasPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACTIVITY_RECOGNITION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val askPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasPerm = it
        if (it) { ActivityRepo.register(ctx); StepCounter.updateAsync(ctx) }
    }

    // Clock for the needs (they change with the time of day); also reloads what
    // the background service saved.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        if (hasPerm) ActivityRepo.register(ctx) else askPerm.launch(Manifest.permission.ACTIVITY_RECOGNITION)
        while (true) {
            StepCounter.update(ctx)
            ActivityRepo.reload()
            now = System.currentTimeMillis()
            delay(30_000)
        }
    }
    // The coding half: the PC Koala (commits, AI quotas, agents), if reachable.
    DisposableEffect(Unit) {
        DeskRepo.holdWifi()
        onDispose { DeskRepo.releaseWifi() }
    }
    LaunchedEffect(Unit) {
        if (!DeskRepo.hasLanPermission(ctx)) return@LaunchedEffect // asked in Agentes
        while (true) {
            DeskRepo.fetch()
            now = System.currentTimeMillis()
            delay(15_000)
        }
    }
    val petBoth = {
        ActivityRepo.pet(System.currentTimeMillis())
        now = System.currentTimeMillis()
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        scope.launch { DeskRepo.pet() }
        Unit
    }

    // Two-frame animation.
    var frame by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) { delay(750); frame = 1 - frame }
    }

    val d = ActivityRepo.day
    val steps = ActivityRepo.stepsToday()
    val sleep = ActivityRepo.sleepLastNight()
    val todayStart = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val bikeToday = BattRepo.bike.trips.count { it.ts >= todayStart }
    val t = LocalTime.now()
    val m = mirror(
        DayInput(
            steps = steps,
            stepGoal = d.stepGoal,
            sleepMin = sleep,
            bikeToday = bikeToday,
            asleepNow = d.asleepNow,
            hour = t.hour + t.minute / 60.0,
            petBoost = petBoostNow(d.petBoost, d.petTs, now),
            code = DeskRepo.codeInput(now),
        )
    )
    val sprite = when (m.pose) {
        Pose.SLEEP -> if (frame == 0) R.drawable.ko_sleep_0 else R.drawable.ko_sleep_1
        Pose.SAD -> R.drawable.ko_sad
        Pose.HAPPY -> if (frame == 0) R.drawable.ko_happy_0 else R.drawable.ko_happy_1
        Pose.IDLE -> if (frame == 0) R.drawable.ko_idle_0 else R.drawable.ko_idle_1
        Pose.WORK -> if (frame == 0) R.drawable.ko_work_0 else R.drawable.ko_work_1
    }

    ToolList { spec ->
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                // Pixel art: scaled without smoothing so it stays crisp. Tap = pet it.
                Image(
                    bitmap = ImageBitmap.imageResource(sprite),
                    contentDescription = "Koala",
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.size(130.dp).clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { petBoth() },
                )
                Text(m.text, style = MaterialTheme.typography.titleMedium)
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Bar("Comida", m.food, FOOD, Modifier.weight(1f))
                Bar("Ánimo", m.mood, MOOD, Modifier.weight(1f))
                Bar("Energía", m.energy, ENERGY, Modifier.weight(1f))
            }
        }
        header(spec, "Tu día lo alimenta")
        info(spec,
            if (steps >= 0) "${fmtSteps(steps)} pasos" else "Pasos: esperando",
            when {
                !hasPerm -> "Falta el permiso de actividad"
                steps < 0 -> "El reloj los manda cada pocos minutos"
                steps >= d.stepGoal -> "¡Meta de ${fmtSteps(d.stepGoal.toLong())} cumplida!"
                else -> "Comida · ${(steps * 100.0 / d.stepGoal).roundToInt()}% de tu meta"
            })
        info(spec,
            if (sleep >= 0) "Dormiste ${fmtSleep(sleep)}" else "Sueño: sin dato",
            when {
                !d.sleepSupported -> "El reloj no comparte el sueño"
                sleep < 0 -> "Energía · se mide esta noche"
                else -> "Energía · meta ${fmtSleep(SLEEP_GOAL_MIN)}"
            })
        info(spec,
            "$bikeToday ${if (bikeToday == 1) "viaje" else "viajes"} en bici",
            "Ánimo · regístralos en Baterías")
        val desk = DeskRepo.desk
        info(spec,
            when {
                desk == null -> "Código: sin PC"
                desk.who != null -> "${desk.who} trabajando"
                else -> "Código: comida ${desk.food}%"
            },
            when {
                desk == null -> "Conéctala en Agentes"
                now - desk.ts > DeskRepo.FRESH_MS -> "Último dato hace ${fmtSpan(now - desk.ts)}"
                else -> "Tus commits lo alimentan · energía ${desk.energy}%"
            })
        action(spec, "Mimar", "Un poco de ánimo · o tócalo", Icons.Rounded.Favorite, Tone.TONAL) { petBoth() }
        action(spec, "Meta: ${fmtSteps(d.stepGoal.toLong())} pasos", "Toca para cambiarla",
            Icons.Rounded.Flag, Tone.VARIANT) {
            val i = GOALS.indexOf(d.stepGoal)
            ActivityRepo.setStepGoal(GOALS[(i + 1) % GOALS.size])
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        }
        info(spec, "Cómo funciona", "Si caminas, duermes, te mueves y programas, él está bien")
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
