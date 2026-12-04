package com.jjas.tools.wear.gym

import android.app.RemoteInput
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.wear.input.RemoteInputIntentHelper
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.Upload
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import com.jjas.tools.wear.ui.Tone
import com.jjas.tools.wear.ui.ToolList
import com.jjas.tools.wear.ui.WhileVisible
import com.jjas.tools.wear.ui.action
import com.jjas.tools.wear.ui.header
import com.jjas.tools.wear.ui.info
import com.jjas.tools.wear.ui.longBuzz
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Gym home: today's routine (from KeepStrong via the PC) and the sessions to copy. */
@Composable
fun GymScreen(onSession: () -> Unit, onSummary: (Int) -> Unit) {
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        GymRepo.init(ctx)
        GymRepo.pickToday() // the saved week already has today's (works without the PC)
    }
    // While visible (not mid-session, at most every 5 min): one Wi-Fi burst to get the week and
    // save the sessions done without network (battery audit 5, #1).
    WhileVisible { GymRepo.init(ctx); GymRepo.syncOnOpen() }
    val r = GymRepo.routine
    val s = GymRepo.session
    val list = rememberTransformingLazyColumnState()

    ToolList(list) { spec ->
        header(spec, "Gym")
        if (s != null) {
            action(spec, "Continuar sesión",
                "${s.routine.name} · ${(s.exIdx + 1).coerceAtMost(s.routine.exercises.size)} de ${s.routine.exercises.size}",
                Icons.Rounded.PlayArrow, Tone.FILLED) { onSession() }
        }
        if (GymRepo.status.isNotEmpty()) info(spec, GymRepo.status, "")
        if (r != null && s == null && r.exercises.isEmpty()) info(spec, "Hoy toca descanso", "Elige otro día abajo si quieres entrenar")
        if (r != null && s == null && r.exercises.isNotEmpty()) {
            info(spec, r.name.ifEmpty { "Entrenamiento" },
                "${r.exercises.size} ejercicios · ${if (r.day == GymRepo.today()) "hoy" else fmtDayStr(r.day)}")
            action(spec, "Empezar", null, Icons.Rounded.PlayArrow, Tone.FILLED) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                GymRepo.start(System.currentTimeMillis())
                onSession()
            }
            r.exercises.forEach { e ->
                action(spec, e.name, planText(e), Icons.Rounded.FitnessCenter, Tone.VARIANT) {
                    // In KeepStrong it may show with its original name.
                    Toast.makeText(ctx, "${e.original} · descanso ${fmtClock(e.rest.toLong())}", Toast.LENGTH_LONG).show()
                }
            }
        }
        if (s == null) {
            // Straight from KeepStrong (skips the PC's 10 min cache): picks up a routine you just updated.
            action(spec, if (GymRepo.loading) "Descargando…" else "Actualizar rutina", r?.plan, Icons.Rounded.Refresh,
                enabled = !GymRepo.loading) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                scope.launch {
                    GymRepo.load(fresh = true)
                    Toast.makeText(ctx, GymRepo.status.ifEmpty { "Rutina al día" }, Toast.LENGTH_SHORT).show()
                }
            }
        }

        if (s == null && GymRepo.week.size > 1) {
            if (GymRepo.looping) info(spec, "Repitiendo el ciclo", "Guardado el ${fmtDayStr(GymRepo.week.first().day)} · conéctate para pesos nuevos")
            header(spec, "Semana")
            GymRepo.upcoming().filter { it.day != r?.day }.forEach { d ->
                val rest = d.exercises.isEmpty()
                action(spec, if (rest) "Descanso" else d.name.ifEmpty { "Entrenamiento" },
                    "${fmtDayStr(d.day)}${if (rest) "" else " · ${d.exercises.size} ejercicios"}",
                    Icons.Rounded.FitnessCenter, Tone.VARIANT, enabled = !rest) {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    GymRepo.choose(d.day) // do this one today
                    scope.launch { list.animateScrollToItem(0) } // its «Empezar» is at the top
                }
            }
        }

        if (GymRepo.toCopy.isNotEmpty()) {
            header(spec, "Por copiar")
            GymRepo.toCopy.forEachIndexed { i, (done, sent) ->
                action(spec, done.routine.name.ifEmpty { "Sesión" },
                    "${fmtDay(done.start)} · ${(done.end - done.start) / 60_000} min${if (sent) " · en la PC" else ""}",
                    Icons.Rounded.ContentCopy) { onSummary(i) }
            }
        }
    }
}

/** The session: one set at a time, with the rest countdown in between. */
@Composable
fun GymSetScreen(onFinished: () -> Unit, onDiscarded: () -> Unit = {}) {
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { GymRepo.init(ctx) }
    val s = GymRepo.session
    if (s == null) {
        ToolList { spec -> info(spec, "Sin sesión", "Empieza desde Gym") }
        return
    }
    val ex = s.current
    val next = s.nextSet()
    // What you're about to log; starts with the plan (or your last set) for each new set.
    var kg by remember(s.exIdx, s.setNumber()) { mutableStateOf(next?.kg ?: 0.0) }
    // Machines in pounds: you type lb, it's saved as kg for KeepStrong (and the lb are kept). Remembered per exercise.
    var inLb by remember(ex?.id) { mutableStateOf(ex != null && GymRepo.inLb(ex.id)) }
    var lb by remember(s.exIdx, s.setNumber()) { mutableStateOf(next?.lb ?: kgToLb(next?.kg ?: 0.0)) }
    var reps by remember(s.exIdx, s.setNumber()) { mutableStateOf(next?.reps ?: 0) }

    // Type or dictate the weight / reps (tap the number).
    val typeWeight = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        parseNumber(r.data?.let { RemoteInput.getResultsFromIntent(it) }?.getCharSequence(KEY_NUM))?.let { v ->
            if (inLb) lb = v else kg = v
        }
    }
    val typeReps = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        parseNumber(r.data?.let { RemoteInput.getResultsFromIntent(it) }?.getCharSequence(KEY_NUM))?.let { reps = it.toInt() }
    }

    // Rest: screen on while it runs and one wake-up at the end to vibrate. The ticking clock lives
    // only in RestBanner, so the rest of the screen isn't redrawn every second (battery audit 5, #3).
    val resting = GymRepo.restUntil > 0L
    WhileVisible(GymRepo.restUntil) {
        val until = GymRepo.restUntil
        if (until == 0L) return@WhileVisible
        val left = until - System.currentTimeMillis()
        if (left > 0) delay(left)
        // Back after a long while (screen was off): no late buzz.
        if (System.currentTimeMillis() - until < 3_000) longBuzz(ctx)
        GymRepo.rest(0)
    }
    val list = rememberTransformingLazyColumnState()
    LaunchedEffect(resting) { list.animateScrollToItem(0) } // countdown at the top; back to the set when it ends
    val view = LocalView.current
    DisposableEffect(resting) {
        view.keepScreenOn = resting
        onDispose { view.keepScreenOn = false }
    }

    ToolList(list) { spec ->
        if (resting) {
            val nextText = if (ex != null && next != null)
                "Sig.: ${ex.name} · ${next.reps} × ${if (inLb) "${fmtKg(next.lb ?: kgToLb(next.kg))} lb" else "${fmtKg(next.kg)} ${ex.unit}"}"
            else null
            item { RestBanner(nextText) }
            action(spec, "Saltar descanso", null, Icons.Rounded.SkipNext) { GymRepo.rest(0) }
        }

        if (ex == null) {
            header(spec, "¡Terminaste!")
            action(spec, "Ver resumen", "Para copiarlo en KeepStrong", Icons.Rounded.CheckCircle, Tone.FILLED) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                GymRepo.finish(System.currentTimeMillis())
                onFinished()
            }
            undoAction(spec, s, haptics)
            exerciseList(spec, s)
            return@ToolList
        }

        header(spec, ex.name)
        val planned = ex.sets.getOrNull(s.setNumber() - 1)
        info(spec, if (planned == null) "Ya completo · serie ${s.setNumber()}" else "Serie ${s.setNumber()} de ${ex.sets.size}",
            planned?.let { "Plan: ${it.reps} × ${fmtKg(it.kg)} ${ex.unit}${if (inLb) " (${fmtKg(kgToLb(it.kg))} lb)" else ""}" } ?: "Serie extra")
        // Tap the number to type it; «Usar lb/kg» below switches the unit (this machine stays in it).
        val toggle = {
            if (inLb) kg = lbToKg(lb) else lb = kgToLb(kg)
            inLb = !inLb
            GymRepo.setLb(ex.id, inLb)
        }
        val askWeight = { typeWeight.launch(numberInput(if (inLb) "Peso en lb" else "Peso en kg")) }
        if (inLb) stepper(spec, "${fmtKg(lb)} lb", "= ${fmtKg(lbToKg(lb))} kg", askWeight, null,
            onMinus = { lb = (lb - 5).coerceAtLeast(0.0) }, onPlus = { lb += 5 })
        else stepper(spec, "${fmtKg(kg)} ${ex.unit}", "= ${fmtKg(kgToLb(kg))} lb", askWeight, null,
            onMinus = { kg = (kg - kgStep(kg - 0.01)).coerceAtLeast(0.0) }, onPlus = { kg += kgStep(kg) })
        stepper(spec, "$reps reps", null, { typeReps.launch(numberInput("Repeticiones")) }, null,
            onMinus = { reps = (reps - 1).coerceAtLeast(0) },
            onPlus = { reps += 1 })
        action(spec, "Hecha", null, Icons.Rounded.CheckCircle, Tone.FILLED) {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            var n = logSet(s, if (inLb) GSet(lbToKg(lb), reps, lb) else GSet(Math.round(kg * 100) / 100.0, reps))
            // Planned sets done: on to the next PENDING exercise (skips the ones you already did).
            if (n.done[n.exIdx].size == ex.sets.size) n = nextPending(n)
            GymRepo.updateAndRest(n, ex.rest, System.currentTimeMillis())
        }
        action(spec, if (inLb) "Usar kg" else "Usar lb", if (inLb) "Esta máquina va en libras" else "Si la máquina va en libras",
            Icons.Rounded.SwapHoriz, Tone.VARIANT) {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            toggle()
        }
        undoAction(spec, s, haptics)
        val pending = nextPending(s)
        action(spec, "Siguiente pendiente", pending.current?.name ?: "Ya no hay: terminar",
            Icons.Rounded.SkipNext, Tone.VARIANT) { GymRepo.rest(0); GymRepo.update(pending) }
        exerciseList(spec, s)
        action(spec, "Terminar sesión", "Mantén presionado", Icons.Rounded.Stop, Tone.VARIANT,
            onLongClick = {
                longBuzz(ctx)
                GymRepo.finish(System.currentTimeMillis())
                onFinished()
            }) { Toast.makeText(ctx, "Mantén presionado para terminar", Toast.LENGTH_SHORT).show() }
        // Started by mistake: throw it away (it doesn't go to «Por copiar» nor to the PC).
        action(spec, "Descartar sesión", "Mantén presionado · no se guarda", Icons.Rounded.Delete, Tone.VARIANT,
            onLongClick = {
                longBuzz(ctx)
                GymRepo.discard()
                onDiscarded()
            }) { Toast.makeText(ctx, "Mantén presionado para descartarla", Toast.LENGTH_SHORT).show() }
    }
}

/** Summary to copy by hand into KeepStrong: times and kg × reps, with what changed from the plan. */
@Composable
fun GymSummaryScreen(idx: Int, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { GymRepo.init(ctx) }
    val entry = GymRepo.toCopy.getOrNull(idx)
    var sending by remember { mutableStateOf(false) }
    // Saved on the PC right away if it's reachable (only while you look at it); you can retry from here.
    WhileVisible(idx, entry?.first?.start) {
        if (entry != null && !entry.second) { sending = true; GymRepo.send(idx); sending = false }
    }

    ToolList { spec ->
        if (entry == null) { info(spec, "Ya copiado", ""); return@ToolList }
        val (s, sent) = entry
        header(spec, "${s.routine.name.ifEmpty { "Sesión" }} · ${fmtDay(s.start)}")
        info(spec, fmtSpan(s.start, s.end), "Cópialo en KeepStrong")
        summary(s).forEach { l ->
            action(spec, l.name, if (l.changed) "${l.sets}\nPlan: ${l.plan}" else l.sets,
                if (l.changed) Icons.Rounded.Edit else Icons.Rounded.CheckCircle,
                if (l.changed) Tone.FILLED else Tone.VARIANT) {
                Toast.makeText(ctx, if (l.changed) "Distinto al plan" else "Igual al plan", Toast.LENGTH_SHORT).show()
            }
        }
        if (!sent) {
            action(spec, if (sending) "Guardando…" else "Guardar en la PC", "Para tu historial", Icons.Rounded.Upload,
                enabled = !sending) {
                scope.launch {
                    sending = true
                    val ok = GymRepo.send(idx)
                    sending = false
                    Toast.makeText(ctx, if (ok) "Guardado en la PC" else "No respondió la PC: revisa que esté prendida y en tu Wi-Fi",
                        Toast.LENGTH_LONG).show()
                }
            }
        } else info(spec, "Guardado en la PC ✓", "")
        action(spec, "Copiado ✓", "Mantén presionado", Icons.Rounded.ContentCopy, Tone.FILLED,
            onLongClick = { longBuzz(ctx); GymRepo.copied(idx); onDone() }) {
            Toast.makeText(ctx, "Mantén presionado al terminar de copiarlo", Toast.LENGTH_SHORT).show()
        }
    }
}

/** The rest countdown: the only part of the set screen that redraws every second. */
@Composable
private fun RestBanner(nextText: String?) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(GymRepo.restUntil) {
        while (GymRepo.restUntil > now) { delay(1_000 - now % 1_000); now = System.currentTimeMillis() }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Descanso", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(fmtClock(((GymRepo.restUntil - now + 999) / 1_000).coerceAtLeast(0)), style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.primary)
        if (nextText != null) Text(nextText, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}

/** «Deshacer última»: the last logged set, even after it moved to another exercise (usability audit #4). */
private fun TransformingLazyColumnScope.undoAction(
    spec: TransformationSpec, s: Session, haptics: androidx.compose.ui.hapticfeedback.HapticFeedback,
) {
    val i = undoTarget(s) ?: return
    val l = s.done[i].last()
    action(spec, "Deshacer última", "${s.routine.exercises[i].name} · ${setText(l)}", Icons.Rounded.Undo) {
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        GymRepo.rest(0)
        GymRepo.update(undoLast(s))
    }
}

/** All the exercises with their progress; tap one to do it now (a machine is busy, go back for an extra set). */
private fun TransformingLazyColumnScope.exerciseList(spec: TransformationSpec, s: Session) {
    header(spec, "Ejercicios")
    s.routine.exercises.forEachIndexed { i, e ->
        val done = isDone(s, i)
        action(spec, e.name, if (i == s.exIdx) "Ahora · ${progressText(s, i)}" else progressText(s, i),
            if (done) Icons.Rounded.CheckCircle else Icons.Rounded.FitnessCenter,
            when { i == s.exIdx -> Tone.FILLED; done -> Tone.VARIANT; else -> Tone.TONAL }) {
            GymRepo.rest(0)
            GymRepo.update(goTo(s, i))
        }
    }
}

private const val KEY_NUM = "num"

/** Keyboard / dictation for a number. */
private fun numberInput(label: String): android.content.Intent {
    val ri = RemoteInput.Builder(KEY_NUM).setLabel(label).build()
    return RemoteInputIntentHelper.createActionRemoteInputIntent().also { RemoteInputIntentHelper.putRemoteInputsExtra(it, listOf(ri)) }
}

/** "−  31.8 kg  +" in one row: tap the value to type it ([onValue]), the line below for [onSub]. */
private fun TransformingLazyColumnScope.stepper(
    spec: TransformationSpec, value: String, sub: String?, onValue: (() -> Unit)?, onSub: (() -> Unit)?,
    onMinus: () -> Unit, onPlus: () -> Unit,
) = item {
    val haptics = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        FilledTonalIconButton(onClick = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onMinus() }) {
            Icon(Icons.Rounded.Remove, contentDescription = "Menos")
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleLarge,
                modifier = if (onValue == null) Modifier else Modifier.clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm); onValue()
                }.padding(horizontal = 8.dp, vertical = 8.dp))
            if (sub != null) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 2.dp).then(if (onSub == null) Modifier else Modifier.clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm); onSub()
                }))
        }
        FilledTonalIconButton(onClick = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onPlus() }) {
            Icon(Icons.Rounded.Add, contentDescription = "Más")
        }
    }
}
