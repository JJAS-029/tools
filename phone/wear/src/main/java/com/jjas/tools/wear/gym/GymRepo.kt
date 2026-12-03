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

    var routine by mutableStateOf<Routine?>(null)
        private set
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

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences("gym", Context.MODE_PRIVATE)
        routine = prefs.getString("routine", null)?.let { runCatching { parseRoutine(it) }.getOrNull() }
        session = prefs.getString("session", null)?.let { decodeSession(it)?.first }
        restUntil = prefs.getLong("restUntil", 0)
        toCopy = prefs.getString("toCopy", null)?.let { s ->
            runCatching { JSONArray(s).let { a -> (0 until a.length()).mapNotNull { decodeSession(a.getString(it)) } } }.getOrNull()
        }.orEmpty()
    }

    fun today(): String = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) // 20261202

    /** Downloads today's routine from the PC (which asks KeepStrong with its key). */
    suspend fun load(fresh: Boolean = false) {
        if (DeskRepo.server.isEmpty()) { status = "Sin PC: configúrala en Koala y agentes"; return }
        status = "Descargando…"
        DeskRepo.holdWifi()
        try {
            val json = DeskRepo.getJson(if (fresh) "/api/gym/hoy?fresca=1" else "/api/gym/hoy")
            val r = json?.let { runCatching { parseRoutine(it) }.getOrNull() }
            status = when {
                json == null -> "No respondió la PC"
                r == null -> if (json.contains("\"hay\":false")) "Hoy no hay entrenamiento" else "No se pudo leer"
                else -> ""
            }
            if (r != null) { routine = r; prefs.edit().putString("routine", routineJson(r).toString()).apply() }
        } finally { DeskRepo.releaseWifi() }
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
        restUntil = until
        prefs.edit().putLong("restUntil", until).apply()
    }

    /** Ends the session: it moves to «Por copiar» (first in the list). */
    fun finish(now: Long) {
        val s = session ?: return
        val done = finish(s, now)
        session = null
        rest(0)
        saveList(listOf(done to false) + toCopy)
        prefs.edit().remove("session").apply()
    }

    fun discard() {
        session = null
        rest(0)
        prefs.edit().remove("session").apply()
    }

    /** Saves it on the PC (gym/stats/reloj_sesiones.json). */
    suspend fun send(i: Int): Boolean {
        val (s, sent) = toCopy.getOrNull(i) ?: return false
        if (sent) return true
        DeskRepo.holdWifi()
        val ok = try { DeskRepo.postJson("/api/gym/sesion", sessionJson(s)) } finally { DeskRepo.releaseWifi() }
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
        prefs.edit().putString("toCopy", JSONArray().apply { toCopy.forEach { put(encodeSession(it.first, it.second)) } }.toString()).apply()
    }
}
