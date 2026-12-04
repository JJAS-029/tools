package com.jjas.tools.wear.gym

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jjas.tools.wear.desk.DeskRepo
import org.json.JSONArray
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Gym state (SharedPreferences): today's routine (downloaded once from the PC), the
 * session in progress and the finished ones waiting to be copied into KeepStrong.
 * No network during the session: only to download the routine and to send the result.
 */
object GymRepo {
    private lateinit var prefs: SharedPreferences

    /** The routine to do: today's from the saved week (or the day you picked); null = nothing saved. */
    var routine by mutableStateOf<Routine?>(null)
        private set
    /** Today and the next 6 days, so it works without the PC (a day with no exercises = rest). */
    var week by mutableStateOf<List<Routine>>(emptyList())
        private set
    private var cycle = 7 // days the plan's cycle lasts
    private var picked: String? = null // another day you chose for today (not saved)
    private var lastRoutine: Routine? = null // older versions: just the downloaded routine
    var session by mutableStateOf<Session?>(null)
        private set
    /** Rest ends at this time (epoch ms); 0 = not resting. */
    var restUntil by mutableStateOf(0L)
        private set
    /** Finished sessions, newest first; second = already saved on the PC. */
    var toCopy by mutableStateOf<List<Pair<Session, Boolean>>>(emptyList())
        private set
    var status by mutableStateOf("")
        private set
    /** Downloading / sending right now (buttons wait). */
    var loading by mutableStateOf(false)
        private set
    private var lastSync = 0L

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences("gym", Context.MODE_PRIVATE)
        lastRoutine = prefs.getString("routine", null)?.let { runCatching { parseRoutine(it) }.getOrNull() }
        week = prefs.getString("week", null)?.let { cycle = parseCycle(it); parseWeek(it) }.orEmpty()
        pickToday()
        session = prefs.getString("session", null)?.let { decodeSession(it)?.first }
        restUntil = prefs.getLong("restUntil", 0)
        toCopy = prefs.getString("toCopy", null)?.let { s ->
            runCatching { JSONArray(s).let { a -> (0 until a.length()).mapNotNull { decodeSession(a.getString(it)) } } }.getOrNull()
        }.orEmpty()
    }

    /** Exercises whose machine is in pounds (you switched them to lb once). */
    fun inLb(id: String): Boolean = prefs.getStringSet("lbEx", emptySet())!!.contains(id)

    fun setLb(id: String, on: Boolean) {
        val set = prefs.getStringSet("lbEx", emptySet())!!.toMutableSet()
        if (on) set += id else set -= id
        prefs.edit().putStringSet("lbEx", set).apply()
    }

    fun today(): String = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) // 20261202

    /** Today's routine from the saved week; works offline (and the day changes on its own). */
    fun pickToday() {
        routine = picked?.let { routineLooped(week, cycle, it) } ?: routineLooped(week, cycle, today())
            ?: lastRoutine?.takeIf { week.isEmpty() || it.day >= (week.lastOrNull()?.day ?: "") }
    }

    /** Today and the next 6 days (repeating the cycle if the saved week is old). */
    fun upcoming(): List<Routine> {
        val t = LocalDate.now()
        return (0L..6L).mapNotNull { routineLooped(week, cycle, t.plusDays(it).format(DateTimeFormatter.BASIC_ISO_DATE)) }
    }

    /** The saved week is old: the routine comes from repeating the cycle (no new weights). */
    val looping: Boolean get() = week.isNotEmpty() && routineFor(week, today()) == null && routine != null

    /** Do another day's routine today (e.g. the one you missed). */
    fun choose(day: String) {
        picked = day.takeIf { it != today() }
        pickToday()
    }

    /** Nothing to talk to: no PC set, or no permission for the home network (Android 17+). */
    private fun noPc(): Boolean {
        if (DeskRepo.server.isEmpty()) { status = "Sin PC: configúrala en Koala y agentes"; return true }
        if (!DeskRepo.hasLanPermission(DeskRepo.appContext())) { status = "Falta el permiso de red local (abre Koala y agentes)"; return true }
        return false
    }

    /**
     * When Gym opens (not mid-session, at most every 5 min): ONE Wi-Fi burst to download
     * the week and save the sessions done without network; stops at the first failure.
     */
    suspend fun syncOnOpen() {
        if (session != null || loading) return
        if (System.currentTimeMillis() - lastSync < 5 * 60_000L) return
        if (noPc()) return
        lastSync = System.currentTimeMillis()
        loading = true
        DeskRepo.holdWifi()
        try {
            if (download(false)) {
                for (i in toCopy.indices) if (!toCopy[i].second && !sendHeld(i)) break
            }
        } finally { DeskRepo.releaseWifi(); loading = false }
    }

    /** «Actualizar rutina»: straight from KeepStrong (skips the PC's 10 min cache). */
    suspend fun load(fresh: Boolean = false) {
        if (loading || noPc()) return
        loading = true
        DeskRepo.holdWifi()
        try { download(fresh) } finally { DeskRepo.releaseWifi(); loading = false }
    }

    /** Downloads the week from the PC (which asks KeepStrong with its key). Wi-Fi already held. */
    private suspend fun download(fresh: Boolean): Boolean {
        status = "Descargando…"
        run {
            val json = DeskRepo.getJson(if (fresh) "/api/gym/hoy?fresca=1" else "/api/gym/hoy", if (fresh) 15_000 else 8_000)
            val w = json?.let { parseWeek(it) }.orEmpty()
            val r = json?.let { runCatching { parseRoutine(it) }.getOrNull() }
            status = when {
                json == null -> if (week.isNotEmpty()) "Sin PC: uso la semana guardada" else "No respondió la PC"
                w.isEmpty() && r == null -> if (json.contains("\"hay\":false")) "Hoy no hay entrenamiento" else "No se pudo leer"
                else -> ""
            }
            // Saved only if something changed (opening Gym every day shouldn't rewrite the same week).
            val c = if (json != null) parseCycle(json) else cycle
            val e = prefs.edit()
            var dirty = false
            if (w.isNotEmpty() && (w != week || c != cycle)) { week = w; cycle = c; e.putString("week", weekJson(w, c)); dirty = true }
            if (r != null && r != lastRoutine) { lastRoutine = r; e.putString("routine", routineJson(r).toString()); dirty = true }
            if (dirty) e.apply()
            pickToday()
            return json != null
        }
    }

    fun start(now: Long) {
        val r = routine ?: return
        update(Session(r, now))
    }

    fun update(s: Session) {
        session = s
        prefs.edit().putString("session", encodeSession(s)).apply()
    }

    fun rest(until: Long) {
        if (until == restUntil) return
        restUntil = until
        prefs.edit().putLong("restUntil", until).apply()
    }

    /** Logs the set state and starts the rest in one write (rest capped 5 s–5 min: a bad value can't keep the screen on). */
    fun updateAndRest(s: Session, restSec: Int, now: Long) {
        session = s
        restUntil = if (s.current != null) now + restSec.coerceIn(5, 300) * 1_000L else 0L
        prefs.edit().putString("session", encodeSession(s)).putLong("restUntil", restUntil).apply()
    }

    /** Ends the session: it moves to «Por copiar» (first in the list). */
    fun finish(now: Long) {
        val s = session ?: return
        val done = finish(s, now)
        session = null
        restUntil = 0
        toCopy = (listOf(done to false) + toCopy).take(20)
        prefs.edit().remove("session").putLong("restUntil", 0).putString("toCopy", listJson()).apply()
    }

    fun discard() {
        session = null
        restUntil = 0
        prefs.edit().remove("session").putLong("restUntil", 0).apply()
    }

    /** Saves it on the PC (gym/stats/reloj_sesiones.json). */
    suspend fun send(i: Int): Boolean {
        if (toCopy.getOrNull(i)?.second != false || loading || noPc()) return toCopy.getOrNull(i)?.second == true
        loading = true
        DeskRepo.holdWifi()
        return try { sendHeld(i) } finally { DeskRepo.releaseWifi(); loading = false }
    }

    private suspend fun sendHeld(i: Int): Boolean {
        val (s, sent) = toCopy.getOrNull(i) ?: return false
        if (sent) return true
        val ok = DeskRepo.postJson("/api/gym/sesion", sessionJson(s))
        if (ok) toCopy.indexOfFirst { it.first == s }.takeIf { it >= 0 }?.let { k ->
            saveList(toCopy.mapIndexed { j, p -> if (j == k) p.first to true else p })
        }
        return ok
    }

    /** You copied it into KeepStrong: off the list. */
    fun copied(i: Int) {
        saveList(toCopy.filterIndexed { j, _ -> j != i })
    }

    private fun saveList(l: List<Pair<Session, Boolean>>) {
        toCopy = l.take(20)
        prefs.edit().putString("toCopy", listJson()).apply()
    }

    private fun listJson(): String = JSONArray().apply { toCopy.forEach { put(encodeSession(it.first, it.second)) } }.toString()
}
