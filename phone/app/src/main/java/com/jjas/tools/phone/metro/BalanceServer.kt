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
                        thread(isDaemon = true) { serve(s) } // one at a time would block a slow client
                    }
                }
            }.onFailure { Log.w(TAG, "balance server: ${it.message}") }
            running = false
        }
    }

    /** Reads the WHOLE request (headers and body) before answering: closing with unread data resets it. */
    private fun serve(sock: java.net.Socket) = runCatching {
        sock.use {
            sock.soTimeout = 5_000
            val input = sock.getInputStream().bufferedReader()
            val first = input.readLine().orEmpty()
            val headers = generateSequence { input.readLine()?.takeIf { it.isNotEmpty() } }.toList()
            val length = headers.firstOrNull { it.startsWith("Content-Length:", true) }?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
            if (length > 0) CharArray(length).let { input.read(it, 0, length) }
            Log.i(TAG, "balance server ← $first · ${headers.joinToString(" | ").take(300)}")
            val path = first.split(' ').getOrNull(1).orEmpty()
            val (code, body) = when {
                path.startsWith("/saldo") -> 200 to """{"ok":true,"cents":$cents,"ts":$ts}"""
                path.startsWith("/ping") -> 200 to """{"ok":true}"""
                else -> 404 to """{"ok":false}"""
            }
            val bytes = body.toByteArray()
            sock.getOutputStream().apply {
                write(("HTTP/1.1 $code ${if (code == 200) "OK" else "Not Found"}\r\nContent-Type: application/json; charset=utf-8\r\n" +
                    "Content-Length: ${bytes.size}\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n").toByteArray())
                write(bytes); flush()
            }
            sock.shutdownOutput()
        }
    }.onFailure { Log.w(TAG, "balance server: ${it.message}") }
}
