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

private fun JSONObject.quota(key: String): Quota? {
    val o = optJSONObject(key) ?: return null
    if (!o.has("pct") || o.isNull("pct")) return null
    return Quota(o.optDouble("pct", 0.0).roundToInt(), o.optLong("reinicio", 0))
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
        val q = Quota(m.optDouble("usadoPct", 0.0).roundToInt(), m.optLong("reinicio", 0))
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
        claude5h = uso.quota("cinco"),
        claudeWeek = uso.quota("semana"),
        gemini5h = g5,
        geminiWeek = gW,
        tokensToday = j.optJSONObject("hoy")?.optLong("tokens", 0) ?: 0,
        water = rutina?.optInt("agua", 0) ?: 0,
        waterGoal = rutina?.optInt("metaAgua", 8) ?: 8,
    )
}

// ---------- Alerts: compare two readings ----------
sealed interface DeskEvent {
    data class Finished(val who: String, val ms: Long) : DeskEvent // ms = -1 if unknown
    data class NeedsYou(val msg: String) : DeskEvent
}

/** What the watch remembers between readings. */
data class Track(
    val claudeSince: Long = 0,
    val agySince: Long = 0,
    val needsTs: Long = 0,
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

    if (cur.needs != null && cur.needsTs != t.needsTs) {
        out += DeskEvent.NeedsYou(cur.needs)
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
    return out to Track(claudeSince, agySince, needsTs)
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
    is DeskEvent.NeedsYou ->
        "Claude te necesita" to e.msg.ifBlank { "Revisa la PC" }
}

private val DAYS = listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")

/** When a quota resets: "a las 14:30" (today), "mañana 00:40" or "jue 14:30". */
fun fmtReset(ts: Long, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
    if (ts <= 0) return ""
    val t = java.time.Instant.ofEpochMilli(ts).atZone(zone)
    val n = java.time.Instant.ofEpochMilli(now).atZone(zone)
    val hm = "%02d:%02d".format(t.hour, t.minute)
    return when (t.toLocalDate()) {
        n.toLocalDate() -> "a las $hm"
        n.toLocalDate().plusDays(1) -> "mañana $hm"
        else -> "${DAYS[t.dayOfWeek.value - 1]} $hm"
    }
}
