package com.jjas.tools.wear.desk

import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * What the PC server (monitor_cel, `GET /api/state`) says about your agents and
 * the PC Koala. Pure logic (org.json only) so it runs in JUnit.
 */
data class Quota(val usedPct: Int, val resetTs: Long) {
    /** What's left (shown instead of what's used: "93% libre"). */
    val freePct: Int get() = (100 - usedPct).coerceIn(0, 100)
}

data class Desk(
    val ts: Long, // when the watch fetched it
    val food: Int, // PC Koala needs (commits feed it, AI quotas give it energy)
    val mood: Int,
    val energy: Int,
    val claude: Boolean, // Claude Code working (or waiting for you)
    val agy: Boolean, // Antigravity working
    val needs: String?, // Claude needs you: message ("" without text), null = no
    val needsTs: Long,
    val model: String,
    val claude5h: Quota?,
    val claudeWeek: Quota?,
    val gemini5h: Quota?, // Antigravity, used %
    val geminiWeek: Quota?,
    val tokensToday: Long,
    val water: Int,
    val waterGoal: Int,
    val permission: Permission? = null, // Claude asks you right now (answer from the watch)
    val job: VoiceJob? = null, // last question / task / idea sent from the watch
    val notice: Notice? = null, // last `avisa` from the terminal
    val repos: List<String> = emptyList(), // repos on the PC (for tasks and ideas)
    val host: String = "", // the PC's name ("iMaps"): tells PCs apart even if their IP changes
) {
    val working: Boolean get() = claude || agy

    /** Who is working, for the texts ("Claude", "Antigravity", "Claude y Antigravity"). */
    val who: String?
        get() = when {
            claude && agy -> "Claude y Antigravity"
            claude -> "Claude"
            agy -> "Antigravity"
            else -> null
        }
}

/** A pending permission request from Claude Code (hook PermissionRequest → monitor_cel). */
data class Permission(
    val id: String,
    val tool: String, // "Bash", "Edit"...
    val summary: String, // the command, file or address
    val project: String,
    val ts: Long,
)

/** Something dictated on the watch and handled by `claude -p` on the PC (or an idea saved to a repo). */
data class VoiceJob(
    val id: String,
    val mode: String, // "pregunta" | "tarea" | "idea"
    val text: String,
    val repo: String,
    val state: String, // "trabajando" | "listo" | "error"
    val answer: String,
    val start: Long,
    val end: Long,
    val agent: String = "", // "claude" | "gemini" ("" for ideas)
    val session: String = "", // conversation id: "Seguir" continues it
) {
    val canFollow: Boolean get() = !busy && session.isNotEmpty() && mode != "idea"

    val busy: Boolean get() = state == "trabajando"
}

/** `avisa` from the terminal: a long command finished. */
data class Notice(val id: String, val title: String, val ok: Boolean, val detail: String, val ts: Long)

// ---------- Several PCs (home, work…) ----------
/** A PC the watch knows: its name, last address and its own token. */
data class Pc(val host: String, val url: String, val token: String) {
    val label: String get() = host.ifBlank { url.removePrefix("http://").substringBefore(":").ifBlank { "PC" } }
}

fun pcsToJson(pcs: List<Pc>): String = org.json.JSONArray().apply {
    pcs.forEach { put(JSONObject().put("host", it.host).put("url", it.url).put("token", it.token)) }
}.toString()

fun pcsFromJson(s: String?): List<Pc> = runCatching {
    val a = org.json.JSONArray(s ?: "[]")
    (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        Pc(o.optString("host"), o.optString("url"), o.optString("token"))
    }
}.getOrDefault(emptyList())

/**
 * Where a server found on the network belongs: the PC with that name, the current
 * one if it has no name yet, or -1 = a new PC.
 */
fun placeFound(pcs: List<Pc>, current: Int, host: String): Int {
    val known = pcs.indexOfFirst { it.host.isNotBlank() && it.host.equals(host, ignoreCase = true) }
    if (known >= 0) return known
    return if (current in pcs.indices && pcs[current].host.isBlank()) current else -1
}

/** "Claude", "Gemini". */
fun agentLabel(agent: String): String = when (agent) {
    "claude" -> "Claude"
    "gemini" -> "Gemini"
    "auto" -> "Auto"
    else -> agent
}

/** "Pregunta", "Tarea", "Idea". */
fun modeLabel(mode: String): String = when (mode) {
    "pregunta" -> "Pregunta"
    "tarea" -> "Tarea"
    "idea" -> "Idea"
    else -> mode
}

/** A window whose renewal time already passed is whole again (100 % left). */
private fun quotaAt(used: Int, reset: Long, now: Long) =
    if (reset in 1 until now) Quota(0, reset) else Quota(used, reset)

private fun JSONObject.quota(key: String, now: Long): Quota? {
    val o = optJSONObject(key) ?: return null
    if (!o.has("pct") || o.isNull("pct")) return null
    return quotaAt(o.optDouble("pct", 0.0).roundToInt(), o.optLong("reinicio", 0), now)
}

private fun need(v: Double) = v.roundToInt().coerceIn(0, 100)

fun parseDesk(json: String, now: Long): Desk {
    val j = JSONObject(json)
    val n = j.optJSONObject("necesidades") ?: JSONObject()
    val uso = j.optJSONObject("uso") ?: JSONObject()
    val nec = j.optJSONObject("claudeNecesita")
    // Antigravity: the "Gemini" group (5 h and weekly), as used %.
    var g5: Quota? = null
    var gW: Quota? = null
    val models = j.optJSONObject("antigravity")?.optJSONArray("modelos")
    if (models != null) for (i in 0 until models.length()) {
        val m = models.optJSONObject(i) ?: continue
        if (!m.optString("grupo").contains("Gemini", ignoreCase = true)) continue
        if (m.isNull("usadoPct")) continue
        val q = quotaAt(m.optDouble("usadoPct", 0.0).roundToInt(), m.optLong("reinicio", 0), now)
        if (m.optString("ventana") == "5h") g5 = q else if (m.optString("ventana") == "weekly") gW = q
    }
    val rutina = j.optJSONObject("rutina")
    return Desk(
        ts = now,
        food = need(n.optDouble("saciedad", 0.0)),
        mood = need(n.optDouble("animo", 0.0)),
        energy = need(n.optDouble("energia", 0.0)),
        claude = j.optBoolean("claude", false),
        agy = j.optBoolean("antigravityActivo", false),
        needs = nec?.optString("mensaje", ""),
        needsTs = nec?.optLong("ts", 0) ?: 0,
        model = uso.optString("modelo", ""),
        claude5h = uso.quota("cinco", now),
        claudeWeek = uso.quota("semana", now),
        gemini5h = g5,
        geminiWeek = gW,
        tokensToday = j.optJSONObject("hoy")?.optLong("tokens", 0) ?: 0,
        water = rutina?.optInt("agua", 0) ?: 0,
        waterGoal = rutina?.optInt("metaAgua", 8) ?: 8,
        permission = j.optJSONObject("permiso")?.let { p ->
            Permission(p.optString("id"), p.optString("herramienta"), p.optString("resumen"),
                p.optString("proyecto"), p.optLong("ts", 0))
        }?.takeIf { it.id.isNotEmpty() },
        job = j.optJSONObject("voz")?.optJSONObject("trabajo")?.let { v ->
            VoiceJob(v.optString("id"), v.optString("modo"), v.optString("texto"), v.optString("repo"),
                v.optString("estado"), v.optString("respuesta"), v.optLong("inicio", 0),
                if (v.isNull("fin")) 0 else v.optLong("fin", 0),
                if (v.isNull("agente")) "" else v.optString("agente"),
                if (v.isNull("sesion")) "" else v.optString("sesion"))
        }?.takeIf { it.id.isNotEmpty() },
        notice = j.optJSONObject("voz")?.optJSONObject("aviso")?.let { a ->
            Notice(a.optString("id"), a.optString("titulo"), a.optBoolean("ok", true), a.optString("detalle"),
                a.optLong("ts", 0))
        }?.takeIf { it.id.isNotEmpty() },
        host = j.optJSONObject("sistema")?.optString("host").orEmpty(),
        repos = j.optJSONObject("voz")?.optJSONArray("repos")?.let { arr ->
            (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotEmpty() }
        } ?: emptyList(),
    )
}

// ---------- Alerts: compare two readings ----------
sealed interface DeskEvent {
    data class Finished(val who: String, val ms: Long) : DeskEvent // ms = -1 if unknown
    data class NeedsYou(val msg: String) : DeskEvent
    data class Ask(val p: Permission) : DeskEvent // answer it from the watch
    data class JobDone(val job: VoiceJob) : DeskEvent // Claude answered / finished the task
    data class Done(val n: Notice) : DeskEvent // `avisa` from the terminal
}

/** What the watch remembers between readings. */
data class Track(
    val claudeSince: Long = 0,
    val agySince: Long = 0,
    val needsTs: Long = 0,
    val askId: String = "",
    val jobId: String = "", // last finished job already announced
    val noticeId: String = "",
)

const val MIN_TURN_MS = 45_000L // same as the server: short turns don't buzz

/**
 * Events between [prev] and [cur]. On the first reading ([prev] = null) only a
 * pending permission request is announced.
 */
fun deskEvents(prev: Desk?, cur: Desk, t: Track): Pair<List<DeskEvent>, Track> {
    val out = mutableListOf<DeskEvent>()
    var claudeSince = t.claudeSince
    var agySince = t.agySince
    var needsTs = t.needsTs

    var askId = t.askId
    // Voice jobs and `avisa`: announce once, and not what was already there on the first reading.
    var jobId = t.jobId
    val job = cur.job
    if (job != null && !job.busy && job.id != t.jobId) {
        if (prev != null || t.jobId.isNotEmpty()) out += DeskEvent.JobDone(job)
        jobId = job.id
    }
    var noticeId = t.noticeId
    val n = cur.notice
    if (n != null && n.id != t.noticeId) {
        if (prev != null || t.noticeId.isNotEmpty()) out += DeskEvent.Done(n)
        noticeId = n.id
    }
    val p = cur.permission
    if (p != null && p.id != t.askId) {
        out += DeskEvent.Ask(p)
        askId = p.id
    }
    if (cur.needs != null && cur.needsTs != t.needsTs) {
        // The same request arrives again ~6 s later as "needs you": only buzz once.
        if (askId.isEmpty() || p == null) out += DeskEvent.NeedsYou(cur.needs)
        needsTs = cur.needsTs
    }
    if (cur.claude && (prev == null || !prev.claude || claudeSince == 0L)) {
        if (claudeSince == 0L) claudeSince = cur.ts
    }
    if (cur.agy && (prev == null || !prev.agy || agySince == 0L)) {
        if (agySince == 0L) agySince = cur.ts
    }
    if (prev != null && prev.claude && !cur.claude) {
        val ms = if (t.claudeSince > 0) cur.ts - t.claudeSince else -1
        if (ms < 0 || ms >= MIN_TURN_MS) out += DeskEvent.Finished("Claude", ms)
    }
    if (prev != null && prev.agy && !cur.agy) {
        val ms = if (t.agySince > 0) cur.ts - t.agySince else -1
        if (ms < 0 || ms >= MIN_TURN_MS) out += DeskEvent.Finished("Antigravity", ms)
    }
    if (!cur.claude) claudeSince = 0
    if (!cur.agy) agySince = 0
    return out to Track(claudeSince, agySince, needsTs, if (p == null) "" else askId, jobId, noticeId)
}

/** "12 min", "1 h 05 min", "40 s". */
fun fmtSpan(ms: Long): String {
    val s = ms / 1000
    return when {
        s < 60 -> "$s s"
        s < 3600 -> "${s / 60} min"
        else -> "%d h %02d min".format(s / 3600, (s % 3600) / 60)
    }
}

/** "1.2 M", "350 k", "800". */
fun fmtTokens(n: Long): String = when {
    n >= 1_000_000 -> "%.1f M".format(java.util.Locale.US, n / 1_000_000.0)
    n >= 1_000 -> "${n / 1000} k"
    else -> "$n"
}

/** Text for a notification. */
fun eventText(e: DeskEvent): Pair<String, String> = when (e) {
    is DeskEvent.Finished ->
        "${e.who} terminó" to (if (e.ms >= 0) "Trabajó ${fmtSpan(e.ms)}" else "Ya puedes revisar")
    is DeskEvent.JobDone ->
        (if (e.job.state == "error") "${modeLabel(e.job.mode)}: no se pudo" else when (e.job.mode) {
            "pregunta" -> "${agentLabel(e.job.agent).ifBlank { "Claude" }} respondió"
            "tarea" -> "Tarea lista · ${e.job.repo}"
            else -> "Idea anotada"
        }) to e.job.answer.ifBlank { e.job.text }
    is DeskEvent.Done ->
        "${if (e.n.ok) "✅" else "❌"} ${e.n.title}" to e.n.detail
    is DeskEvent.Ask ->
        "Claude pide: ${e.p.tool}" to e.p.summary.ifBlank { e.p.project }
    is DeskEvent.NeedsYou ->
        "Claude te necesita" to e.msg.ifBlank { "Revisa la PC" }
}

private val DAYS = listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")

/**
 * When a quota renews, as every Koala shows it (docs/datos-compartidos.md in
 * koala_monitor): "Se renueva 16:40" today, "Se renueva jue 26 19:39" otherwise.
 */
fun fmtReset(ts: Long, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
    if (ts <= 0) return ""
    val t = java.time.Instant.ofEpochMilli(ts).atZone(zone)
    val n = java.time.Instant.ofEpochMilli(now).atZone(zone)
    val hm = "%02d:%02d".format(t.hour, t.minute)
    return if (t.toLocalDate() == n.toLocalDate()) "Se renueva $hm"
    else "Se renueva ${DAYS[t.dayOfWeek.value - 1]} ${t.dayOfMonth} $hm"
}

// ---------- Quotas shown as what's left (same rules as the other Koalas) ----------
const val WARN_FREE = 25 // amber and "⚠" at 25 % left or less (75 % used)
const val CRIT_FREE = 10 // red at 10 % left or less (90 % used)

/** 0 = fine, 1 = amber, 2 = red. */
fun quotaLevel(free: Int): Int = when {
    free <= CRIT_FREE -> 2
    free <= WARN_FREE -> 1
    else -> 0
}

/** "62%" or "⚠ 20%". */
fun fmtFree(free: Int): String = if (free <= WARN_FREE) "⚠ $free%" else "$free%"

/** Same colours as the monitor_cel panel (style.css): Claude terracotta, Gemini blue. */
const val CLAUDE_ARGB = 0xFFF49D73 // --md-claude
const val CLAUDE_WEEK_ARGB = 0xFFF8C4AA // lighter tint of --md-claude for the weekly arc
const val GEMINI_ARGB = 0xFF7CACF8 // --md-gemini
const val AMBER_ARGB = 0xFFF5CC53 // --md-amber
const val RED_ARGB = 0xFFF26868 // --md-red-strong
const val GREEN_ARGB = 0xFF6DD58C // --md-green

/** Needs bar colour like the panel (koala.js colorBarra): red < 25, amber < 50, green. */
fun needArgb(v: Int): Long = when {
    v < 25 -> RED_ARGB
    v < 50 -> AMBER_ARGB
    else -> GREEN_ARGB
}

fun quotaArgb(free: Int, base: Long): Long = when (quotaLevel(free)) {
    2 -> RED_ARGB
    1 -> AMBER_ARGB
    else -> base
}
