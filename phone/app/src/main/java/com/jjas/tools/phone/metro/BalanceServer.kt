package com.jjas.tools.phone.metro

import android.util.Log
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import kotlin.concurrent.thread

/**
 * The Tarjeta MI balance for the Amazfit (Zepp OS): its service runs inside the Zepp app on
 * this same phone and asks here (http://127.0.0.1:4790/saldo). Only on the phone's loopback
 * (nobody on the Wi-Fi can reach it) and only for 30 min after reading the card: nothing
 * stays running in the background.
 */
object BalanceServer {
    private const val TAG = "MiCard"
    const val PORT = 4790
    private const val LIFE_MS = 30 * 60_000L

    @Volatile private var cents = -1
    @Volatile private var ts = 0L
    @Volatile private var until = 0L
    @Volatile private var running = false

    /** A card was read: serve its balance for the next 30 min. */
    fun offer(c: Int, t: Long) {
        cents = c; ts = t; until = System.currentTimeMillis() + LIFE_MS
        if (running) return
        running = true
        thread(name = "jjas-saldo", isDaemon = true) {
            runCatching {
                ServerSocket(PORT, 4, InetAddress.getByName("127.0.0.1")).use { server ->
                    server.soTimeout = 15_000
                    while (System.currentTimeMillis() < until) {
                        val s = try { server.accept() } catch (e: SocketTimeoutException) { continue }
                        s.use { sock ->
                            sock.soTimeout = 3_000
                            val req = sock.getInputStream().bufferedReader().readLine().orEmpty() // GET /saldo HTTP/1.1
                            val (code, body) = when {
                                req.startsWith("GET /saldo") -> 200 to """{"ok":true,"cents":$cents,"ts":$ts}"""
                                req.startsWith("GET /ping") -> 200 to """{"ok":true}"""
                                else -> 404 to """{"ok":false}"""
                            }
                            val bytes = body.toByteArray()
                            sock.getOutputStream().apply {
                                write(("HTTP/1.1 $code OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\n" +
                                    "Connection: close\r\n\r\n").toByteArray())
                                write(bytes); flush()
                            }
                        }
                    }
                }
            }.onFailure { Log.w(TAG, "balance server: ${it.message}") }
            running = false
        }
    }
}
