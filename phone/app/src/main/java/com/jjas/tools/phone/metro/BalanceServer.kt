package com.jjas.tools.phone.metro

import android.content.Context
import android.util.Log
import com.jjas.tools.phone.rides.RideSync
import com.jjas.tools.phone.rides.ridesFromJson
import com.jjas.tools.phone.rides.ridesToJson
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/**
 * What the Amazfit (Zepp OS) asks this phone for: its service runs inside the Zepp app on this
 * same phone and calls http://127.0.0.1:4790. Only on the phone's loopback (nobody on the Wi-Fi
 * can reach it). It lives as long as this app's process does (Android ends it when it wants):
 *  - /saldo: the Tarjeta MI balance, for 30 min after reading the card.
 *  - /rodadas: bike rides from Health Connect (Zepp writes the Bip Max's), read right then.
 */
object BalanceServer {
    private const val TAG = "MiCard"
    const val PORT = 4790
    private const val LIFE_MS = 30 * 60_000L

    @Volatile private var cents = -1
    @Volatile private var ts = 0L
    @Volatile private var until = 0L
    @Volatile private var running = false
    @Volatile private var app: Context? = null

    // ——— The watch's key ———
    // Once linked, only whoever has the key (the watch) gets an answer: other apps on the phone don't.
    // Linking: «Vincular reloj» in Ajustes opens 2 minutes in which /vincular hands the key once.
    @Volatile private var pairUntil = 0L
    private fun keyPrefs(ctx: Context) = ctx.getSharedPreferences("server", Context.MODE_PRIVATE)
    fun linked(ctx: Context) = keyPrefs(ctx).getBoolean("linked", false)
    fun startPairing(ctx: Context) {
        val p = keyPrefs(ctx)
        if (p.getString("key", null) == null) {
            val b = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
            p.edit().putString("key", b.joinToString("") { "%02x".format(it) }).apply()
        }
        pairUntil = System.currentTimeMillis() + 120_000
        start(ctx)
    }
    fun pairing() = System.currentTimeMillis() < pairUntil
    fun unlink(ctx: Context) { keyPrefs(ctx).edit().clear().apply(); pairUntil = 0 }

    /** null = go on; otherwise the answer (code, body) for a request without the right key. Pure but for the prefs. */
    private fun guard(ctx: Context, path: String, headers: List<String>): Pair<Int, String>? {
        val p = keyPrefs(ctx)
        if (path.startsWith("/vincular")) {
            val key = p.getString("key", null)
            if (!pairing() || key == null) return 403 to """{"ok":false,"error":"cerrado"}"""
            pairUntil = 0
            p.edit().putBoolean("linked", true).apply()
            return 200 to """{"ok":true,"key":"$key"}"""
        }
        if (!p.getBoolean("linked", false)) return null
        val sent = headers.firstOrNull { it.startsWith("X-AlDia:", true) }?.substringAfter(':')?.trim()
        return if (sent != null && sent == p.getString("key", null)) null else 401 to """{"ok":false,"error":"llave"}"""
    }

    /** A card was read: serve its balance for the next 30 min. */
    fun offer(c: Int, t: Long, ctx: Context? = null) {
        cents = c; ts = t; until = System.currentTimeMillis() + LIFE_MS
        start(ctx)
    }

    /** Starts listening if it isn't already (app opened, ride check, card read). */
    fun start(ctx: Context?) {
        if (ctx != null) app = ctx.applicationContext
        synchronized(this) {
            if (running) return
            running = true
        }
        thread(name = "jjas-local", isDaemon = true) {
            runCatching {
                ServerSocket().apply { reuseAddress = true; bind(java.net.InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT), 4) }.use { server ->
                    // A few at a time (a slow client doesn't block the rest; many connections can't pile up threads)
                    val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
                    while (true) {
                        val s = server.accept()
                        pool.execute { serve(s) }
                    }
                }
            }.onFailure { Log.w(TAG, "local server: ${it.message}") }
            running = false
        }
    }

    /** Health Connect read now (8 s at most) and the rides known so far. */
    @Volatile private var lastSync = 0L

    private val syncLock = Any() // its own lock: a slow Health Connect read doesn't block start()

    /** [force] = the watch's «Buscar rodadas» button: reads Health Connect even inside the 45 s. */
    private fun rides(force: Boolean = false): String {
        val ctx = app ?: return """{"ok":false,"error":"sin_app"}"""
        // One Health Connect read per 45 s at most (the watch may ask twice in a row); fresh = it finished in time
        val fresh = synchronized(syncLock) {
            if (!force && System.currentTimeMillis() - lastSync < 45_000) true
            else runCatching { runBlocking { withTimeoutOrNull(8_000) { RideSync.sync(ctx) } } }.getOrNull()
                .also { if (it != null) lastSync = System.currentTimeMillis() } != null
        }
        val known = ridesFromJson(ctx.getSharedPreferences("rides", Context.MODE_PRIVATE).getString("known", "") ?: "")
        val access = runCatching { runBlocking { RideSync.refreshAccess(ctx) }; RideSync.ui.value.hasAccess }.getOrDefault(false)
        // A bike change made on the phone (charged, range, km left) travels to the watch here
        val edit = com.jjas.tools.phone.watch.WatchState.bikeEdit(ctx)?.let { ""","bikeEdit":$it""" } ?: ""
        return """{"ok":true,"access":$access,"fresh":$fresh$edit,${ridesToJson(known).trim().removePrefix("{")}"""
    }

    /** Voice notes from the watch: /nota (state), /nota/repetir, /nota/detener, /nota/activar?on=0|1. */
    private fun nota(path: String): String {
        val v = com.jjas.tools.phone.voice.VoiceNotes
        app?.let { if (v.ui.value.status.isEmpty()) v.load(it) }
        when {
            path.startsWith("/nota/repetir") -> v.replay().let { if (it != "ok") return """{"ok":false,"error":"$it"}""" }
            path.startsWith("/nota/detener") -> v.stop()
            path.startsWith("/nota/activar") -> app?.let { v.setEnabled(it, !path.contains("on=0")) }
        }
        return v.json()
    }

    /** Reads the WHOLE request (headers and body) before answering: closing with unread data resets it. */
    private fun serve(sock: java.net.Socket) = runCatching {
        sock.use {
            sock.soTimeout = 5_000
            val input = sock.getInputStream().bufferedReader()
            val first = input.readLine().orEmpty()
            val headers = generateSequence { input.readLine()?.takeIf { it.isNotEmpty() } }.take(60).toList()
            // Only the watch (Zepp's service) calls here. A web page open in a browser is refused (audit 2026-12-30)
            if (fromWebPage(headers)) return@runCatching
            val length = headers.firstOrNull { it.startsWith("Content-Length:", true) }?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
            // The watch sends ASCII-only JSON (\u escapes), so characters = bytes
            val reqBody = if (length in 1..32_000) {
                val buf = CharArray(length); var got = 0
                while (got < length) { val n = input.read(buf, got, length - got); if (n < 0) break; got += n }
                String(buf, 0, got)
            } else ""
            Log.i(TAG, "local server ← $first")
            val path = first.split(' ').getOrNull(1).orEmpty()
            val denied = app?.let { guard(it, path, headers) }
            val (code, body) = if (denied != null) denied else when {
                path.startsWith("/saldo") ->
                    if (System.currentTimeMillis() < until) 200 to """{"ok":true,"cents":$cents,"ts":$ts}"""
                    else 200 to """{"ok":false,"error":"sin_lectura"}"""
                path.startsWith("/rodadas") -> 200 to rides(path.contains("forzar=1"))
                path.startsWith("/nota") -> 200 to nota(path)
                path.startsWith("/lugares") && reqBody.isNotEmpty() -> 200 to (app?.let { com.jjas.tools.phone.watch.WatchState.savePlaces(it, reqBody) } ?: """{"ok":false}""")
                path.startsWith("/bici") && reqBody.isNotEmpty() -> 200 to (app?.let { com.jjas.tools.phone.watch.WatchState.saveBike(it, reqBody) } ?: """{"ok":false}""")
                path.startsWith("/pila") -> {
                    // ?reloj=72: the watch's battery, for the morning/night summary
                    Regex("""reloj=(\d{1,3})""").find(path)?.groupValues?.get(1)?.toIntOrNull()?.let { lv ->
                        app?.let { com.jjas.tools.phone.brief.Brief.setWatchBattery(it, lv) }
                    }
                    200 to phoneBattery()
                }
                path.startsWith("/gasto") -> 200 to (app?.let { a -> runCatching {
                    if (reqBody.isNotEmpty()) com.jjas.tools.phone.money.WatchSpend.add(a, reqBody) else com.jjas.tools.phone.money.WatchSpend.state(a)
                }.getOrElse { """{"ok":false}""" } } ?: """{"ok":false}""")
                path.startsWith("/ping") -> 200 to """{"ok":true}"""
                else -> 404 to """{"ok":false}"""
            }
            val bytes = body.toByteArray()
            sock.getOutputStream().apply {
                write(("HTTP/1.1 $code ${when (code) { 200 -> "OK"; 401 -> "Unauthorized"; 403 -> "Forbidden"; else -> "Not Found" }}\r\nContent-Type: application/json; charset=utf-8\r\n" +
                    "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray())
                write(bytes); flush()
            }
            sock.shutdownOutput()
        }
    }.onFailure { Log.w(TAG, "local server: ${it.message}") }

    /** The phone's battery for the watch menu: {"ok":true,"lv":64,"charging":false,"fullMin":35}. */
    /**
     * A request made by a web page: its Origin/Referer is a site, or the browser marks it as an image, frame,
     * script or a «no-cors» call (an <img> or fetch to here). Zepp's own fetch is none of those. Pure.
     */
    internal fun fromWebPage(headers: List<String>): Boolean {
        fun h(name: String) = headers.firstOrNull { it.startsWith("$name:", true) }?.substringAfter(':')?.trim()?.lowercase()
        if (listOfNotNull(h("Origin"), h("Referer")).any { it.startsWith("http://") || it.startsWith("https://") }) return true
        h("Sec-Fetch-Dest")?.let { if (it != "empty") return true }
        h("Sec-Fetch-Mode")?.let { if (it == "no-cors" || it == "navigate") return true }
        return false
    }

    /** Samsung can answer isCharging=false while plugged in and charging: ask the system's battery notice too. */
    fun charging(ctx: android.content.Context): Boolean {
        val bm = ctx.getSystemService(android.os.BatteryManager::class.java)
        if (bm?.isCharging == true) return true
        val st = ctx.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)) ?: return false
        val status = st.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
        val plugged = st.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0
        return status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
            (plugged && status != android.os.BatteryManager.BATTERY_STATUS_DISCHARGING && status != android.os.BatteryManager.BATTERY_STATUS_NOT_CHARGING &&
                status != android.os.BatteryManager.BATTERY_STATUS_FULL)
    }

    /** When Android doesn't say: what's missing (µAh) over what's coming in (µA). -1 if it can't tell. */
    private fun estimateFullMin(bm: android.os.BatteryManager, lv: Int): Long {
        val counter = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER).toLong()
        val now = Math.abs(bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE).toLong())
            .takeIf { it > 50 } ?: Math.abs(bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).toLong())
        if (counter <= 0 || lv !in 1..99 || now < 50) return -1
        // Some phones give mA instead of µA
        val current = if (now < 10_000) now * 1000 else now
        val missing = counter * (100 - lv) / lv
        // The last part (after ~80 %) goes slower: count it as half speed
        val slow = if (lv < 80) counter * 20 / lv else missing
        val fast = missing - slow
        return ((fast + slow * 2) * 60 / current).takeIf { it in 1..1440 } ?: -1
    }

    private fun phoneBattery(): String {
        val ctx = app ?: return """{"ok":false}"""
        val bm = ctx.getSystemService(android.os.BatteryManager::class.java) ?: return """{"ok":false}"""
        val lv = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 } ?: return """{"ok":false}"""
        val charging = charging(ctx)
        var fullMin = if (charging) bm.computeChargeTimeRemaining().takeIf { it > 0 }?.let { it / 60_000 } ?: -1L else -1L
        if (charging && fullMin < 0) fullMin = estimateFullMin(bm, lv)
        return org.json.JSONObject().put("ok", true).put("lv", lv).put("charging", charging)
            .put("fullMin", fullMin).toString()
    }
}
