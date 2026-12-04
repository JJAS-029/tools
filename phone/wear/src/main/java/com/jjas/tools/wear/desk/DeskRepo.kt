package com.jjas.tools.wear.desk

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import com.jjas.tools.wear.koala.CodeInput

/**
 * Talks to the PC server (monitor_cel, port 4747) over the home Wi-Fi.
 * The watch asks for Wi-Fi even while it is on Bluetooth with the phone,
 * because the Bluetooth proxy can't reach the local network.
 */
const val LAN_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

object DeskRepo {
    private const val TAG = "Desk"
    const val PORT = 4747
    private lateinit var prefs: SharedPreferences
    private lateinit var app: Context

    /** True if the app may talk to devices on the home network (Android 17+). */
    fun hasLanPermission(ctx: Context): Boolean =
        android.os.Build.VERSION.SDK_INT < 37 ||
            ctx.checkSelfPermission(LAN_PERMISSION) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private var lastSearch = 0L

    enum class Link { IDLE, SEARCHING, OK, OFFLINE, NOT_FOUND }

    var desk by mutableStateOf<Desk?>(null)
        private set
    var link by mutableStateOf(Link.IDLE)
        private set
    var server by mutableStateOf("") // address of the current PC
        private set
    var alerts by mutableStateOf(false) // watch service on (buzz when agents finish)
        private set

    @Volatile private var wifi: Network? = null
    private var wifiCb: ConnectivityManager.NetworkCallback? = null
    @Volatile private var holders = 0

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        app = ctx.applicationContext
        prefs = app.getSharedPreferences("desk", Context.MODE_PRIVATE)
        alerts = prefs.getBoolean("alerts", false)
        // Several PCs; before there was only one ("server" + "token").
        pcs = pcsFromJson(prefs.getString("pcs", null)).ifEmpty {
            val old = prefs.getString("server", "") ?: ""
            if (old.isEmpty()) emptyList() else listOf(Pc("", old, prefs.getString("token", "") ?: ""))
        }
        pcIndex = prefs.getInt("pc", 0).coerceIn(0, (pcs.size - 1).coerceAtLeast(0))
        applyPc()
        repo = prefs.getString("repo", "tools") ?: "tools"
        loadPending()
        agent = prefs.getString("agent", "auto") ?: "auto"
        // Last reading, to show something while offline.
        prefs.getString("last", null)?.let { s ->
            runCatching { desk = parseDesk(s, prefs.getLong("lastTs", 0)) }
        }
    }

    // ---------- PCs ----------
    var pcs by mutableStateOf<List<Pc>>(emptyList())
        private set
    var pcIndex by mutableStateOf(0)
        private set

    /** Watch token (~/.claude/koala/reloj-token on the PC): lets you answer Claude's requests. */
    var token by mutableStateOf("")
        private set

    val pcName: String get() = pcs.getOrNull(pcIndex)?.label ?: "PC"

    private fun applyPc() {
        val p = pcs.getOrNull(pcIndex)
        server = p?.url.orEmpty()
        token = p?.token.orEmpty()
    }

    private fun savePcs(list: List<Pc>, index: Int) {
        pcs = list
        pcIndex = index.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        applyPc()
        prefs.edit().putString("pcs", pcsToJson(list)).putInt("pc", pcIndex).apply()
    }

    private fun updateCurrent(f: (Pc) -> Pc) {
        val list = pcs.ifEmpty { listOf(Pc("", "", "")) }.toMutableList()
        val i = pcIndex.coerceIn(0, list.size - 1)
        list[i] = f(list[i])
        savePcs(list, i)
    }

    private fun normalize(url: String): String {
        var u = url.trim().removeSuffix("/")
        if (u.isEmpty()) return ""
        if (!u.startsWith("http")) u = "http://$u"
        if (!u.substringAfter("://").contains(":")) u = "$u:$PORT"
        return u
    }

    /** Address of the current PC (typed, adb or found). */
    fun saveServer(url: String) {
        val u = normalize(url)
        if (u.isNotEmpty()) updateCurrent { it.copy(url = u) }
    }

    fun saveToken(t: String) = updateCurrent { it.copy(token = t.trim().lowercase()) }

    /** Next saved PC (home, work…). */
    fun nextPc() {
        if (pcs.size > 1) { savePcs(pcs, (pcIndex + 1) % pcs.size); desk = null; link = Link.IDLE }
    }

    /** A server answered at [url] with name [host]: update that PC, or add it. */
    private fun found(url: String, host: String) {
        val i = placeFound(pcs, pcIndex, host)
        if (i < 0) savePcs(pcs + Pc(host, url, ""), pcs.size)
        else savePcs(pcs.toMutableList().also { it[i] = it[i].copy(host = host, url = url) }, i)
    }

    fun saveAlerts(on: Boolean) {
        alerts = on
        prefs.edit().putBoolean("alerts", on).apply()
    }

    /** The coding half of the Koala, if the reading is recent. */
    fun codeInput(now: Long): CodeInput? {
        val d = desk ?: return null
        if (now - d.ts > FRESH_MS) return null
        return CodeInput(d.food, d.mood, d.energy, d.who, d.needs != null)
    }

    const val FRESH_MS = 20 * 60_000L

    // ---------- Wi-Fi ----------
    /** Keeps the Wi-Fi up while someone needs it (screen open or the service). */
    @Synchronized
    fun holdWifi() {
        holders++
        if (wifiCb != null) return
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { wifi = network }
            override fun onLost(network: Network) { if (wifi == network) wifi = null }
        }
        wifiCb = cb
        runCatching {
            cm.requestNetwork(
                NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), cb,
            )
        }.onFailure {
            Log.w(TAG, "wifi request failed", it)
            wifiCb = null
            holders = (holders - 1).coerceAtLeast(0)
        }
    }

    @Synchronized
    fun releaseWifi() {
        holders = (holders - 1).coerceAtLeast(0)
        if (holders > 0) return
        val cb = wifiCb ?: return
        runCatching { app.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(cb) }
        wifiCb = null
        wifi = null
    }

    /** The requested Wi-Fi, or the current network if it already is Wi-Fi. */
    private suspend fun waitWifi(): Network? {
        wifi?.let { return it }
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val active = cm.activeNetwork
        if (active != null &&
            cm.getNetworkCapabilities(active)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        ) return active
        // Nobody asked for Wi-Fi (a widget, a receiver): don't sit waiting for it.
        if (holders == 0) return null
        val w = withTimeoutOrNull(8_000) { while (wifi == null) delay(200); wifi }
        Log.i(TAG, "wifi: ${w ?: "not available"}")
        return w
    }

    // ---------- HTTP ----------
    /**
     * [authToken]: the token of THIS server (default: the current PC's). Searching sends none,
     * and each saved PC only ever gets its own token (security audit 2026-12-02, S8/S10).
     */
    private fun open(
        net: Network?, url: String, timeout: Int, readTimeout: Int = timeout, authToken: String = token,
    ): HttpURLConnection {
        val u = URL(url)
        val c = (net?.openConnection(u) ?: u.openConnection()) as HttpURLConnection
        // With the token the server knows the watch is listening (and lets it answer).
        if (authToken.isNotEmpty()) c.setRequestProperty("X-Koala-Token", authToken)
        c.connectTimeout = timeout
        c.readTimeout = readTimeout
        return c
    }

    private fun get(net: Network?, url: String, timeout: Int = 4000, authToken: String = token): String? = runCatching {
        val c = open(net, url, timeout, authToken = authToken)
        try {
            if (c.responseCode != 200) null else c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }.onFailure { Log.w(TAG, "GET $url: $it") }.getOrNull()

    /**
     * Reads the server. Returns the new reading, or null if it isn't reachable.
     * [allowSearch]: only a visible screen may sweep the network for the PC (253
     * connections), at most every 2 minutes; services and widgets never do.
     */
    suspend fun fetch(allowSearch: Boolean = false): Desk? = withContext(Dispatchers.IO) {
        val mayScan = allowSearch && hasLanPermission(app) &&
            System.currentTimeMillis() - lastSearch > SEARCH_EVERY_MS
        if (server.isEmpty() && !(mayScan && search())) { link = Link.NOT_FOUND; return@withContext null }
        // No Wi-Fi: the Bluetooth proxy can't reach the home network, don't even try.
        val net = waitWifi() ?: run { link = Link.OFFLINE; return@withContext null }
        var body = get(net, "$server/api/state")
        if (body == null || !body.contains("necesidades")) {
            // Maybe you're at the other place: try the other saved PCs first (cheap).
            for ((i, p) in pcs.withIndex()) {
                if (i == pcIndex || p.url.isEmpty()) continue
                val b = get(net, "${p.url}/api/state", 2500, authToken = p.token)
                if (b != null && b.contains("necesidades")) {
                    savePcs(pcs, i)
                    body = b
                    break
                }
            }
        }
        if ((body == null || !body.contains("necesidades")) && mayScan) {
            // The router gives the PC a new IP now and then: look for it again.
            if (search()) body = get(net, "$server/api/state")
        }
        if (body == null || !body.contains("necesidades")) {
            link = Link.OFFLINE
            return@withContext null
        }
        val now = System.currentTimeMillis()
        val d = runCatching { parseDesk(body, now) }.getOrNull() ?: return@withContext null
        desk = d
        link = Link.OK
        if (d.host.isNotBlank() && pcs.getOrNull(pcIndex)?.host != d.host) updateCurrent { it.copy(host = d.host) }
        // Saved for offline use; writing ~15 KB on every reading is wasteful (rule A1/A2).
        if (now - lastPersist > PERSIST_EVERY_MS) {
            lastPersist = now
            prefs.edit().putString("last", body).putLong("lastTs", now).apply()
        }
        d
    }

    private var lastPersist = 0L
    private const val PERSIST_EVERY_MS = 60_000L
    private const val SEARCH_EVERY_MS = 120_000L

    /**
     * Live channel `/events/reloj` (monitor_cel): the PC pushes a small reading (~0.5 KB)
     * only when something changes, plus a heartbeat every 25 s. Calls [onEvent] with each
     * reading (null on a heartbeat) until it returns false or the connection drops.
     * Returns false if it couldn't connect at all (old server, PC off).
     */
    suspend fun stream(onEvent: suspend (Desk?) -> Boolean): Boolean = withContext(Dispatchers.IO) {
        if (server.isEmpty()) return@withContext false
        val net = waitWifi() ?: return@withContext false
        // Connect fast (4 s); then a read may wait up to 60 s (the heartbeat is every 25 s).
        val c = runCatching { open(net, "$server/events/reloj", 4_000, LIVE_READ_TIMEOUT_MS) }.getOrNull()
            ?: return@withContext false
        try {
            blockingIo(c) {
            val ok = runCatching { c.responseCode == 200 }.getOrDefault(false)
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (!ok) return@blockingIo false // couldn't connect: not "connected"
            liveOpen++
            try {
            c.inputStream.bufferedReader().use { r ->
                while (true) {
                    val line = r.readLine() ?: break
                    val keep = when {
                        line.startsWith("data: ") -> {
                            val d = runCatching { parseDesk(line.substring(6), System.currentTimeMillis()) }
                                .getOrNull() ?: continue
                            desk = d
                            link = Link.OK
                            onEvent(d)
                        }
                        line.startsWith(":") -> onEvent(null) // heartbeat
                        else -> true
                    }
                    if (!keep) break
                }
            }
            } finally { liveOpen-- }
            true
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive() // closed because we were cancelled
            Log.w(TAG, "live channel dropped: $e")
            true // it did connect; the caller goes back to polling
        }
    }

    /** Live channels open right now («Avisarme» and/or the screen): avoid opening a second one. */
    @Volatile var liveOpen = 0
        private set

    /**
     * Runs blocking I/O on [c]. If the coroutine is cancelled (screen off, timeout, service
     * stopped) the socket is closed at once, exactly once, so a blocked read returns.
     */
    private suspend fun <T> blockingIo(c: HttpURLConnection, block: suspend () -> T): T =
        kotlinx.coroutines.coroutineScope {
            val closed = java.util.concurrent.atomic.AtomicBoolean(false)
            fun close() { if (closed.compareAndSet(false, true)) runCatching { c.disconnect() } }
            // UNDISPATCHED: the watcher is in place before any I/O starts (no start-up race).
            val watcher = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                try { kotlinx.coroutines.awaitCancellation() } finally { close() }
            }
            try { block() } finally { watcher.cancel(); close() }
        }

    private const val LIVE_READ_TIMEOUT_MS = 60_000 // heartbeat every 25 s

    // ---------- Small JSON calls for other screens (Gym) ----------
    /** GET [path] on the current PC with its token (null if unreachable). Needs the Wi-Fi held by the caller. */
    fun appContext(): Context = app

    suspend fun getJson(path: String, timeout: Int = 8_000): String? = withContext(Dispatchers.IO) {
        if (server.isEmpty() || !hasLanPermission(app)) return@withContext null
        val net = waitWifi() ?: return@withContext null
        val c = runCatching { open(net, "$server$path", 4_000, timeout) }.getOrNull() ?: return@withContext null
        try {
            blockingIo(c) { if (c.responseCode == 200) c.inputStream.bufferedReader().readText() else null }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
    }

    /** POST JSON [body] to [path] on the current PC with its token; true if it answered ok. */
    suspend fun postJson(path: String, body: String): Boolean = withContext(Dispatchers.IO) {
        if (server.isEmpty() || !hasLanPermission(app)) return@withContext false
        val net = waitWifi() ?: return@withContext false
        val c = runCatching { open(net, "$server$path", 4_000, 8_000) }.getOrNull() ?: return@withContext false
        try {
            blockingIo(c) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(body.toByteArray()) }
                c.responseCode == 200 && c.inputStream.bufferedReader().readText().contains("\"ok\":true")
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { false }
    }

    /** A saved PC seen at a new address, waiting for you to confirm it on the watch. */
    var pendingMove by mutableStateOf<Pc?>(null)
        private set

    /** You confirmed it: that PC (with its token) now lives at the new address. */
    fun confirmMove() {
        val m = pendingMove ?: return
        pendingMove = null
        found(m.url, m.host)
    }

    fun rejectMove() { pendingMove = null }

    /** Sends an action to the PC Koala (fire and forget). */
    suspend fun post(json: String) = withContext(Dispatchers.IO) {
        if (server.isEmpty()) return@withContext
        runCatching {
            val c = open(waitWifi() ?: return@runCatching, "$server/api/action", 3000)
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(json.toByteArray()) }
            c.responseCode
            c.disconnect()
        }
    }

    enum class Answer { OK, BAD_TOKEN, GONE, OFFLINE }

    /** Answers Claude's pending request ([allow] = Permitir). */
    suspend fun answer(id: String, allow: Boolean): Answer = withContext(Dispatchers.IO) {
        if (server.isEmpty()) return@withContext Answer.OFFLINE
        val net = waitWifi() ?: return@withContext Answer.OFFLINE // never over Bluetooth
        val c = runCatching { open(net, "$server/api/permiso/responder", 4000) }.getOrNull()
            ?: return@withContext Answer.OFFLINE
        val r = try { blockingIo(c) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            val body = org.json.JSONObject().put("id", id).put("decision", if (allow) "allow" else "deny")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val text = runCatching { (if (code == 200) c.inputStream else c.errorStream).bufferedReader().readText() }
                .getOrDefault("")
            when {
                code == 403 -> Answer.BAD_TOKEN
                text.contains("\"ok\":true") -> Answer.OK
                else -> Answer.GONE
            }
        } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Answer.OFFLINE }
        if (r == Answer.OK) desk = desk?.copy(permission = null)
        r
    }

    enum class Sent { OK, BUSY, BAD_TOKEN, OFFLINE }

    /**
     * Dictated on the watch: [mode] "pregunta" (Claude answers, read-only), "tarea" (Claude does it in [repo];
     * permissions come back to the watch) or "idea" (saved to [repo]/docs/ideas.md).
     */
    /** A question/task/idea dictated while the PC was unreachable: sent as soon as it's back. */
    data class Pending(val mode: String, val text: String, val repo: String?)

    var pending by mutableStateOf<Pending?>(null)
        private set

    private fun loadPending() {
        pending = prefs.getString("pendingVoice", null)?.let { s ->
            runCatching { org.json.JSONObject(s).let { Pending(it.getString("mode"), it.getString("text"), it.optString("repo").ifEmpty { null }) } }.getOrNull()
        }
    }

    fun keepPending(mode: String, text: String, repo: String?) {
        pending = Pending(mode, text, repo)
        prefs.edit().putString("pendingVoice", org.json.JSONObject().put("mode", mode).put("text", text)
            .put("repo", repo ?: "").toString()).apply()
    }

    /** Sends the kept one (Wi-Fi already held by the caller). */
    suspend fun sendPending(): Sent? {
        val p = pending ?: return null
        val r = send(p.mode, p.text, p.repo)
        if (r == Sent.OK || r == Sent.BAD_TOKEN) { pending = null; prefs.edit().remove("pendingVoice").apply() }
        return r
    }

    fun dropPending() { pending = null; prefs.edit().remove("pendingVoice").apply() }

    suspend fun send(mode: String, text: String, repo: String?, follow: Boolean = false): Sent =
        withContext(Dispatchers.IO) {
        if (server.isEmpty()) return@withContext Sent.OFFLINE
        val net = waitWifi() ?: return@withContext Sent.OFFLINE // never over Bluetooth
        val c = runCatching { open(net, "$server/api/voz", 6000) }.getOrNull() ?: return@withContext Sent.OFFLINE
        try { blockingIo(c) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            val body = org.json.JSONObject().put("modo", mode).put("texto", text)
            if (repo != null) body.put("repo", repo)
            body.put("agente", agent)
            if (follow) body.put("seguir", true)
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val resp = runCatching { (if (code == 200) c.inputStream else c.errorStream).bufferedReader().readText() }
                .getOrDefault("")
            when {
                code == 403 -> Sent.BAD_TOKEN
                resp.contains("\"ok\":true") -> Sent.OK
                resp.contains("ocupado") -> Sent.BUSY
                else -> Sent.OFFLINE
            }
        } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Sent.OFFLINE }
    }

    /** Who answers: "auto" (Claude unless its quota is low and Gemini has more), "claude" or "gemini". */
    var agent by mutableStateOf("auto")
        private set

    fun nextAgent() {
        agent = when (agent) { "auto" -> "claude"; "claude" -> "gemini"; else -> "auto" }
        prefs.edit().putString("agent", agent).apply()
    }

    /** Repo for tasks and ideas (cycled on the screen). */
    var repo by mutableStateOf("tools")
        private set

    fun saveRepo(r: String) {
        repo = r
        prefs.edit().putString("repo", r).apply()
    }

    /** Pets reach the PC Koala too (the VS Code and phone Koalas see them). */
    suspend fun pet() {
        post("""{"tipo":"accion","accion":"mimar"}""")
        post("""{"tipo":"efecto","accion":"mimar"}""")
    }

    /**
     * Looks for the server on the watch's own Wi-Fi network (/24): tries port
     * 4747 on every address, then confirms with /api/state.
     */
    suspend fun search(): Boolean = withContext(Dispatchers.IO) {
        lastSearch = System.currentTimeMillis()
        link = Link.SEARCHING
        val net = waitWifi()
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val lp: LinkProperties? = net?.let { cm.getLinkProperties(it) }
        val mine = lp?.linkAddresses?.map { it.address }?.filterIsInstance<Inet4Address>()?.firstOrNull()
        Log.i(TAG, "search: net=$net ip=$mine")
        if (net == null || mine == null) { link = Link.NOT_FOUND; return@withContext false }
        val b = mine.address
        val prefix = "${b[0].toInt() and 255}.${b[1].toInt() and 255}.${b[2].toInt() and 255}."
        val self = b[3].toInt() and 255
        val open = coroutineScope {
            (1..254).filter { it != self }.chunked(64).flatMap { chunk ->
                chunk.map { h ->
                    async {
                        val ok = runCatching {
                            net.socketFactory.createSocket().use { s: Socket ->
                                s.connect(InetSocketAddress(prefix + h, PORT), 1500); true
                            }
                        }.getOrDefault(false)
                        if (ok) prefix + h else null
                    }
                }.awaitAll()
            }.filterNotNull()
        }
        Log.i(TAG, "search: port $PORT open on $open")
        for (ip in open) {
            val url = "http://$ip:$PORT"
            // No token while searching: anything with port 4747 open could be listening.
            val b = get(net, "$url/api/state", 3000, authToken = "")
            if (b?.contains("necesidades") == true) {
                val host = runCatching { parseDesk(b, 0).host }.getOrDefault("")
                // A known PC with a token that shows up at a new address is NOT moved silently:
                // anything on the network can claim that name. You confirm it on the watch
                // (security audit 2026-12-02: no automatic proof, it could be relayed or cracked).
                val i = placeFound(pcs, pcIndex, host)
                val known = pcs.getOrNull(i)
                if (known != null && known.token.isNotEmpty() && known.url != url) {
                    pendingMove = Pc(host, url, "")
                    link = Link.NOT_FOUND
                    Log.i(TAG, "search: $host at $url, waiting for your confirmation")
                    return@withContext false
                }
                found(url, host)
                link = Link.OK
                Log.i(TAG, "server found at $url")
                return@withContext true
            }
        }
        link = Link.NOT_FOUND
        false
    }
}
