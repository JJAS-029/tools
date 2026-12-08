package com.jjas.tools.wear.desk

import android.app.RemoteInput
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Reply
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mic
import android.widget.Toast
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.input.RemoteInputIntentHelper
import android.Manifest
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.padding
import com.jjas.tools.wear.battery.BattRepo
import com.jjas.tools.wear.koala.ActivityRepo
import com.jjas.tools.wear.koala.KoalaRainbow
import com.jjas.tools.wear.koala.NeedsBars
import com.jjas.tools.wear.koala.QuotaArc
import com.jjas.tools.wear.koala.QuotaLegend
import com.jjas.tools.wear.koala.SLEEP_GOAL_MIN
import com.jjas.tools.wear.koala.fmtSleep
import com.jjas.tools.wear.koala.koalaNow
import com.jjas.tools.wear.koala.koalaSprite
import com.jjas.tools.wear.ui.HoldWifiWhileVisible
import com.jjas.tools.wear.ui.Tone
import com.jjas.tools.wear.ui.WhileVisible
import com.jjas.tools.wear.ui.ToolList
import com.jjas.tools.wear.ui.WavyRing
import com.jjas.tools.wear.ui.action
import com.jjas.tools.wear.ui.header
import com.jjas.tools.wear.ui.info
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private val CLAUDE = Color(CLAUDE_ARGB) // same colours as the other Koalas
private val GEMINI = Color(GEMINI_ARGB)
private const val KEY_SERVER = "server"
private const val KEY_TOKEN = "token"
private const val KEY_VOICE = "voice"

/** Usage colour: calm until 70 %, then warm, red near the limit. */
private fun freeColor(free: Int, base: Color) = when (quotaLevel(free)) {
    2 -> Color(RED_ARGB)
    1 -> Color(AMBER_ARGB)
    else -> base
}

@Composable
fun AgentsScreen(onPcSettings: () -> Unit = {}, pcOnly: Boolean = false) {
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Since when the screen has seen each agent working (for "12 min").
    var claudeSince by remember { mutableLongStateOf(0L) }
    var agySince by remember { mutableLongStateOf(0L) }

    // Android 17: permission to talk to devices on your own network.
    var lanOk by remember { mutableStateOf(DeskRepo.hasLanPermission(ctx)) }
    // Two permissions asked one after the other (both at once, the system can drop the second).
    var askActNext by remember { mutableStateOf(false) }
    val askLan = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { lanOk = it; askActNext = true }
    LaunchedEffect(Unit) { if (!lanOk) askLan.launch(LAN_PERMISSION) else askActNext = true }
    // ---- Koala: asleep/awake from Health Services, pets, two-frame animation ----
    var actOk by remember {
        mutableStateOf(ctx.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED)
    }
    val askAct = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        actOk = it
        if (it) ActivityRepo.register(ctx)
    }
    LaunchedEffect(askActNext) {
        if (!askActNext) return@LaunchedEffect
        if (actOk) ActivityRepo.register(ctx) else askAct.launch(Manifest.permission.ACTIVITY_RECOGNITION)
    }
    var frame by remember { mutableStateOf(0) }
    WhileVisible { while (true) { delay(750); frame = 1 - frame } }
    val petBoth = {
        ActivityRepo.pet(System.currentTimeMillis())
        now = System.currentTimeMillis()
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        scope.launch { DeskRepo.pet() }
        Unit
    }

    // Wi-Fi and reading only while the screen is on (they stop when it turns off).
    HoldWifiWhileVisible(lanOk)
    WhileVisible(lanOk, DeskRepo.server) { // a new PC restarts the loop (and closes the old channel)
        if (!lanOk) return@WhileVisible
        var firstTry = true
        var backoff = 5_000L
        while (true) {
            // Only the first reading may sweep the network for the PC (rule R5).
            val d = DeskRepo.fetch(allowSearch = firstTry && DeskRepo.server.isEmpty())
            firstTry = false
            ActivityRepo.reload() // what the background service saved (sleep)
            now = System.currentTimeMillis()
            if (d == null) {
                // PC unreachable: wait longer each time (5, 10, 20, 30 s).
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(30_000)
                continue
            }
            backoff = 5_000L
            // Live channel while the screen is on: the PC pushes only changes (rule R3).
            // «Avisarme» already listens live: its readings update DeskRepo.desk, the screen follows it.
            if (DeskRepo.liveOpen > 0) { delay(15_000); continue }
            val t0 = System.currentTimeMillis()
            DeskRepo.stream { e ->
                if (e != null) withContext(Dispatchers.Main) {
                    now = System.currentTimeMillis()
                    claudeSince = if (e.claude) (if (claudeSince == 0L) now else claudeSince) else 0L
                    agySince = if (e.agy) (if (agySince == 0L) now else agySince) else 0L
                }
                true // until the screen turns off (cancellation closes the socket)
            }
            // The channel isn't there (old server) or dropped at once: poll calmly instead.
            if (System.currentTimeMillis() - t0 < 15_000) delay(15_000)
        }
    }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) DeskService.start(ctx) // without notifications «Avisarme» can't warn you
    }
    // Voice: the same keyboard/mic screen for the three modes; [voiceMode] remembers which one.
    var voiceMode by remember { mutableStateOf("pregunta") }
    var voiceFollow by remember { mutableStateOf(false) }
    var sendingVoice by remember { mutableStateOf(false) }
    val dictate = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val text = r.data?.let { RemoteInput.getResultsFromIntent(it) }?.getCharSequence(KEY_VOICE)
        // The keyboard/mic screen paused us (Wi-Fi released): hold it ourselves while sending.
        if (!text.isNullOrBlank()) scope.launch {
            DeskRepo.holdWifi()
            sendingVoice = true // «Enviando…» and the buttons wait (no double dictation)
            try {
            val sent = DeskRepo.send(voiceMode, text.toString(),
                if (voiceMode == "pregunta") null else DeskRepo.repo, follow = voiceFollow)
            // In "auto" the PC picks the agent: read it back before saying who got it.
            val who = if (sent == DeskRepo.Sent.OK) DeskRepo.fetch()?.job?.agent.orEmpty() else ""
            val name = agentLabel(who.ifBlank { DeskRepo.agent }).takeIf { it != "Auto" } ?: "tu agente"
            Toast.makeText(ctx, when (sent) {
                DeskRepo.Sent.OK -> if (voiceMode == "idea") "Anotando…" else "Enviado a $name"
                DeskRepo.Sent.BUSY -> "Sigue con lo anterior"
                DeskRepo.Sent.BAD_TOKEN -> "Token incorrecto"
                DeskRepo.Sent.OFFLINE -> "Sin PC: lo guardé y lo mando al reconectar"
            }, Toast.LENGTH_SHORT).show()
            // Dictated in vain otherwise: keep it and send it when the PC answers again.
            if (sent == DeskRepo.Sent.OFFLINE) DeskRepo.keepPending(voiceMode, text.toString(),
                if (voiceMode == "pregunta") null else DeskRepo.repo)
            } finally { DeskRepo.releaseWifi(); sendingVoice = false }
        }
    }
    val startDictation: (String, String, Boolean) -> Unit = { mode, label, follow ->
        voiceMode = mode
        voiceFollow = follow
        val ri = RemoteInput.Builder(KEY_VOICE).setLabel(label).build()
        val i = RemoteInputIntentHelper.createActionRemoteInputIntent()
        RemoteInputIntentHelper.putRemoteInputsExtra(i, listOf(ri))
        dictate.launch(i)
    }
    val typeToken = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val text = r.data?.let { RemoteInput.getResultsFromIntent(it) }?.getCharSequence(KEY_TOKEN)
        if (!text.isNullOrBlank()) {
            DeskRepo.saveToken(text.toString())
            Toast.makeText(ctx, "Token guardado", Toast.LENGTH_SHORT).show()
        }
    }
    val answer: (String, Boolean) -> Unit = { id, allow ->
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        scope.launch {
            val r = DeskRepo.answer(id, allow)
            Toast.makeText(ctx, answerText(r, allow), Toast.LENGTH_SHORT).show()
        }
    }
    val typeServer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val text = r.data?.let { RemoteInput.getResultsFromIntent(it) }?.getCharSequence(KEY_SERVER)
        if (!text.isNullOrBlank()) {
            DeskRepo.saveServer(text.toString())
            Toast.makeText(ctx, "Dirección guardada · conectando…", Toast.LENGTH_SHORT).show()
            scope.launch {
                DeskRepo.holdWifi()
                try { DeskRepo.fetch() } finally { DeskRepo.releaseWifi() }
            }
        }
    }

    val d = DeskRepo.desk
    val link = DeskRepo.link
    // Something dictated without the PC: send it as soon as the PC answers (this screen holds the Wi-Fi).
    LaunchedEffect(link, DeskRepo.pending) {
        if (link == DeskRepo.Link.OK && DeskRepo.pending != null && DeskRepo.sendPending() == DeskRepo.Sent.OK)
            Toast.makeText(ctx, "Enviado lo que dictaste sin PC", Toast.LENGTH_SHORT).show()
    }
    val fresh = d != null && now - d.ts < 30_000
    val c5 = d?.claude5h

    // A new request scrolls the list to the top, where its card is.
    val listState = rememberTransformingLazyColumnState()
    val p = d?.permission
    LaunchedEffect(p?.id) { if (p != null) listState.animateScrollToItem(0) }

    // Less empty space at the top: the rainbow starts right under the clock.
    ToolList(listState, topPadding = 26.dp) { spec ->
        if (pcOnly) {
        header(spec, "Ajustes de PC")
        // Your PC changed address (router/DHCP): confirm it's really yours before sending the token there.
        DeskRepo.pendingMove?.let { m ->
            action(spec, "¿${m.label} ahora en ${m.url.removePrefix("http://").substringBefore(":")}?",
                "Confírmalo solo si es tu PC", Icons.Rounded.Check, Tone.FILLED) {
                DeskRepo.confirmMove()
                scope.launch { DeskRepo.fetch() }
            }
            action(spec, "No es mi PC", null, Icons.Rounded.Block, Tone.VARIANT) { DeskRepo.rejectMove() }
        }
        if (DeskRepo.pcs.size > 1) action(spec, "PC: ${DeskRepo.pcName}", "Toca para cambiar · ${DeskRepo.pcs.size} guardadas",
            Icons.Rounded.Computer, Tone.VARIANT) {
            DeskRepo.nextPc()
            scope.launch { DeskRepo.fetch() }
        }
        info(spec,
            when (link) {
                DeskRepo.Link.OK -> "Conectado"
                DeskRepo.Link.SEARCHING -> "Buscando en tu Wi-Fi..."
                DeskRepo.Link.OFFLINE -> "La PC no responde"
                DeskRepo.Link.NOT_FOUND -> "No encontré la PC"
                DeskRepo.Link.IDLE -> "Conectando..."
            },
            DeskRepo.server.removePrefix("http://").ifBlank { "Abre el panel en la PC" })
        action(spec, "Buscar la PC", "En tu red Wi-Fi · si es otra, se agrega", Icons.Rounded.Search, Tone.VARIANT,
            enabled = link != DeskRepo.Link.SEARCHING) {
            scope.launch { if (DeskRepo.search()) DeskRepo.fetch() }
        }
        action(spec, "Escribir dirección", "Ejemplo: 192.168.1.12", Icons.Rounded.Edit, Tone.VARIANT) {
            val ri = RemoteInput.Builder(KEY_SERVER).setLabel("IP de la PC").build()
            val i = RemoteInputIntentHelper.createActionRemoteInputIntent()
            RemoteInputIntentHelper.putRemoteInputsExtra(i, listOf(ri))
            typeServer.launch(i)
        }
        action(spec, if (DeskRepo.token.isEmpty()) "Token del reloj" else "Token guardado",
            "Para aprobar a Claude desde aquí", Icons.Rounded.Key, Tone.VARIANT) {
            val ri = RemoteInput.Builder(KEY_TOKEN).setLabel("Token (8 letras)").build()
            val i = RemoteInputIntentHelper.createActionRemoteInputIntent()
            RemoteInputIntentHelper.putRemoteInputsExtra(i, listOf(ri))
            typeToken.launch(i)
        }
            return@ToolList
        }
        // Claude is asking right now: first thing on screen, answer from the wrist.
        if (p != null && fresh) {
            header(spec, "Claude pide permiso")
            info(spec, p.tool.ifBlank { "Herramienta" }, p.summary.take(120).ifBlank { p.project })
            if (DeskRepo.token.isEmpty()) {
                info(spec, "Falta el token", "Escríbelo abajo para responder")
            } else {
                action(spec, "Permitir", p.project.ifBlank { null }, Icons.Rounded.Check, Tone.FILLED) { answer(p.id, true) }
                action(spec, "Denegar", null, Icons.Rounded.Block, Tone.VARIANT) { answer(p.id, false) }
            }
        }

        // The Koala in the middle, the quota rainbow over it (what's left), its needs below.
        val m = koalaNow(now)
        val arcs = listOf(
            QuotaArc("5 h", c5?.freePct, Color(quotaArgb(c5?.freePct ?: 100, CLAUDE_ARGB))),
            QuotaArc("Sem.", d?.claudeWeek?.freePct, Color(quotaArgb(d?.claudeWeek?.freePct ?: 100, CLAUDE_WEEK_ARGB))),
            QuotaArc("Gem.", d?.gemini5h?.freePct, Color(quotaArgb(d?.gemini5h?.freePct ?: 100, GEMINI_ARGB))),
        )
        item { KoalaRainbow(arcs, koalaSprite(m.pose, frame), petBoth) }
        item { QuotaLegend(arcs) }
        item {
            Text(m.text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
        }
        item { NeedsBars(m) }
        // Who is working right now.
        info(spec,
            when {
                !lanOk -> "Falta el permiso de red local"
                d == null -> "Sin datos de la PC"
                !fresh -> "Sin conexión con la PC"
                d.needs != null -> "Claude te necesita"
                d.claude && d.agy -> "Claude y Antigravity trabajan"
                d.claude -> "Claude trabajando"
                d.agy -> "Antigravity trabajando"
                else -> "Nadie trabaja ahora"
            },
            when {
                d == null -> ""
                // Old data first: never show a stale «working» / «needs you» as if it were now.
                !fresh -> "Sin conexión · último dato hace ${fmtSpan(now - d.ts)}"
                d.needs != null -> d.needs.ifBlank { "Revisa la PC" }
                d.claude && claudeSince > 0 && now - claudeSince > 60_000 -> "Va ${fmtSpan(now - claudeSince)}"
                d.agy && agySince > 0 && now - agySince > 60_000 -> "Va ${fmtSpan(now - agySince)}"
                else -> "Al momento"
            })
        if (!lanOk) action(spec, "Dar permiso de red local", "Para hablar con tu PC · o en Ajustes",
            Icons.Rounded.Computer, Tone.FILLED) { com.jjas.tools.wear.ui.openAppSettings(ctx) }

        header(spec, "Tu día lo alimenta")
        val sleep = ActivityRepo.sleepLastNight()
        if (!actOk) action(spec, "Dar permiso de actividad", "Para saber cuándo duermes · o en Ajustes",
            Icons.Rounded.Bedtime, Tone.FILLED) { com.jjas.tools.wear.ui.openAppSettings(ctx) }
        info(spec,
            if (sleep >= 0) "Dormiste ${fmtSleep(sleep)}" else "Sueño: sin dato",
            when {
                !ActivityRepo.day.sleepSupported -> "El reloj no comparte el sueño"
                sleep < 0 -> "Energía · se mide esta noche"
                else -> "Energía · meta ${fmtSleep(SLEEP_GOAL_MIN)}"
            })
        val todayStart = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault())
            .toInstant().toEpochMilli()
        val bikeToday = BattRepo.bike.trips.count { it.ts >= todayStart }
        info(spec, "$bikeToday ${if (bikeToday == 1) "viaje" else "viajes"} en bici",
            "Comida y ánimo · rodada o Baterías")
        if (d != null) info(spec, "Koala de la PC: comida ${d.food}%", "Lo que guardas de tu código lo alimenta")
        action(spec, "Mimar", "Un poco de ánimo · o tócalo", Icons.Rounded.Favorite, Tone.TONAL) { petBoth() }
        info(spec, "Cómo funciona", "Si duermes, sales en bici y programas, él está bien")

        header(spec, "Cuotas")
        val cw = d?.claudeWeek
        info(spec, "Claude · semana ${cw?.freePct?.let { "${fmtFree(it)} libre" } ?: "—"}",
            cw?.let { fmtReset(it.resetTs, now) } ?: "")
        val g5 = d?.gemini5h
        val gw = d?.geminiWeek
        info(spec, "Gemini · 5 h ${g5?.freePct?.let { "${fmtFree(it)} libre" } ?: "—"}",
            gw?.let { "Semana ${it.freePct}% libre" } ?: "Antigravity")
        if (d != null) info(spec, "${fmtTokens(d.tokensToday)} tokens hoy", d.model.ifBlank { "Claude Code" })

        header(spec, "En el reloj")
        val on = DeskRepo.alerts
        action(spec, if (on) "Avisos activados" else "Avisarme",
            if (on) "Toca para apagarlos" else "Vibra cuando terminen o te pidan permiso",
            if (on) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
            if (on) Tone.FILLED else Tone.TONAL,
        ) {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            if (on) DeskService.stop(ctx)
            else if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
            else DeskService.start(ctx)
        }

        header(spec, "Voz")
        val job = d?.job
        if (job != null) info(spec,
            "${modeLabel(job.mode)}${if (job.agent.isNotEmpty()) " · ${agentLabel(job.agent)}" else ""}" +
                "${if (job.mode != "pregunta") " · ${job.repo}" else ""}: " +
                if (job.busy) "trabajando…" else if (job.state == "error") "no se pudo" else "listo",
            if (job.busy) "«${job.text.take(80)}» · ${fmtSpan(now - job.start)}"
            else job.answer.take(160).ifBlank { job.text.take(80) })
        val busy = job?.busy == true
        val noToken = DeskRepo.token.isEmpty()
        DeskRepo.pending?.let { p ->
            action(spec, if (link == DeskRepo.Link.OK) "Enviar lo pendiente" else "Pendiente: sin PC",
                "«${p.text.take(60)}» · mantén para borrarlo", Icons.Rounded.Mic, Tone.FILLED,
                enabled = !busy && !noToken,
                onLongClick = { DeskRepo.dropPending(); Toast.makeText(ctx, "Borrado", Toast.LENGTH_SHORT).show() }) {
                scope.launch {
                    DeskRepo.holdWifi()
                    val r = try { DeskRepo.sendPending() } finally { DeskRepo.releaseWifi() }
                    Toast.makeText(ctx, if (r == DeskRepo.Sent.OK) "Enviado" else "Aún sin PC", Toast.LENGTH_SHORT).show()
                }
            }
        }
        if (sendingVoice) info(spec, "Enviando…", "")
        action(spec, "Hacer una pregunta", if (noToken) "Falta el token" else "Dicta o escribe",
            Icons.Rounded.Mic, Tone.TONAL, enabled = !busy && !noToken && !sendingVoice) {
            startDictation("pregunta", "¿Qué le preguntas?", false)
        }
        action(spec, "Encárgale una tarea", "En ${DeskRepo.repo} · los permisos te llegan aquí",
            Icons.Rounded.Terminal, Tone.TONAL, enabled = !busy && !noToken && !sendingVoice) {
            startDictation("tarea", "¿Qué hace en ${DeskRepo.repo}?", false)
        }
        action(spec, "Anota una idea", "En tus ideas de ${DeskRepo.repo}",
            Icons.Rounded.Lightbulb, Tone.TONAL, enabled = !busy && !noToken && !sendingVoice) {
            startDictation("idea", "Tu idea", false)
        }
        // Follow-up in the same conversation (same agent and repo).
        if (job != null && job.canFollow) action(spec, "Seguir", "Misma conversación con ${agentLabel(job.agent)}",
            Icons.Rounded.Reply, Tone.FILLED, enabled = !noToken) {
            startDictation(job.mode, "¿Qué más?", true)
        }
        action(spec, "Agente: ${agentLabel(DeskRepo.agent)}",
            if (DeskRepo.agent == "auto") "Claude, o Gemini si a Claude le queda poco" else "Toca para cambiarlo",
            Icons.Rounded.Psychology, Tone.VARIANT) {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            DeskRepo.nextAgent()
        }
        val repos = d?.repos.orEmpty()
        if (repos.size > 1) action(spec, "Proyecto: ${DeskRepo.repo}", "Toca para cambiarlo",
            Icons.Rounded.Folder, Tone.VARIANT) {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            val i = repos.indexOf(DeskRepo.repo)
            DeskRepo.saveRepo(repos[(i + 1) % repos.size])
        }
        d?.notice?.let { n ->
            info(spec, "${if (n.ok) "Listo" else "Falló"}: ${n.title}", "${n.detail} · hace ${fmtSpan(now - n.ts)}")
        }

        // Daily screen: only an address change to confirm shows here; the rest lives in «Ajustes de PC».
        DeskRepo.pendingMove?.let { m ->
            action(spec, "¿${m.label} ahora en ${m.url.removePrefix("http://").substringBefore(":")}?",
                "Confírmalo solo si es tu PC", Icons.Rounded.Check, Tone.FILLED) {
                DeskRepo.confirmMove()
                scope.launch { DeskRepo.fetch() }
            }
            action(spec, "No es mi PC", null, Icons.Rounded.Block, Tone.VARIANT) { DeskRepo.rejectMove() }
        }
        action(spec, "Ajustes de PC", when (link) {
            DeskRepo.Link.OK -> "Conectado · ${DeskRepo.pcName}"
            DeskRepo.Link.OFFLINE -> "La PC no responde"
            DeskRepo.Link.NOT_FOUND -> "No encontré la PC"
            DeskRepo.Link.SEARCHING -> "Buscando…"
            DeskRepo.Link.IDLE -> "Conectando…"
        }, Icons.Rounded.Settings, Tone.VARIANT) { onPcSettings() }
    }
}
