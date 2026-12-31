package com.jjas.tools.phone.metro

import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.nfc.tech.MifareClassic
import android.nfc.tech.NfcA
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Test reader for the Tarjeta MI (CDMX): which chip it is and what it lets anyone read.
 * Only commands that need no key (version, application and file lists, file settings)
 * and reads of files the card itself marks as free to read. It never tries to guess or
 * break the operator's keys; on MIFARE Classic it only tries the public factory key.
 * The card's UID is not shown (it identifies the card).
 */
object MiCardProbe {
    private const val TAG = "MiCard"
    private val _result = MutableStateFlow("")
    val result: StateFlow<String> = _result

    /** Last balance read (cents), for the phone screen. */
    private val _balance = MutableStateFlow<Pair<Int, Long>?>(null)
    val balance: StateFlow<Pair<Int, Long>?> = _balance
    private var lastSent: Pair<Int, Long>? = null

    /** The last read, after the app was closed. */
    fun load(ctx: android.content.Context) {
        val p = ctx.getSharedPreferences("micard", android.content.Context.MODE_PRIVATE)
        if (_balance.value == null && p.contains("cents")) _balance.value = p.getInt("cents", 0) to p.getLong("ts", 0)
    }

    fun reading() { _result.value = "Leyendo la tarjeta… no la muevas" }

    /** A card was tapped: read the balance, show it and send it to the watch. */
    fun onTag(tag: Tag, ctx: android.content.Context) {
        // Fast path: select the transport app + one balance query (battery audit 6, H3).
        val cents = IsoDep.get(tag)?.let { runCatching { quickBalance(it) }.getOrNull() }
        if (cents == null) {
            // Only when that fails: the full scan, to the log, to see why.
            // The full scan (card data) only in the debug build, to see why (audit 2026-12-30)
            if (com.jjas.tools.phone.voice.debug(ctx)) Log.i(TAG, runCatching { probe(tag) }.getOrElse { "Error al leer: ${it.message}" })
            _result.value = "No pude leer el saldo. Acerca la tarjeta otra vez, sin moverla."
            return
        }
        val ts = System.currentTimeMillis()
        _balance.value = cents to ts
        BalanceServer.offer(cents, ts) // the Amazfit (Zepp) asks for it here for the next 30 min
        ctx.getSharedPreferences("micard", android.content.Context.MODE_PRIVATE).edit()
            .putInt("cents", cents).putLong("ts", ts).apply() // still there after closing the app
        // Same balance again within a minute (a double tap): no need to wake the watch (H4).
        val prev = lastSent
        if (prev != null && prev.first == cents && ts - prev.second < 60_000) {
            _result.value = "Saldo leído: ${"$%.2f".format(cents / 100.0)} · ya estaba en el reloj"
            return
        }
        lastSent = cents to ts
        _result.value = "Saldo leído: ${"$%.2f".format(cents / 100.0)} · listo para tu reloj (30 min)"
        sendToWatch(ctx, cents, ts)
    }

    /** Calypso: SELECT 1TIC.ICA + SV Get (read-only, no key). Cents, or null. */
    private fun quickBalance(iso: IsoDep): Int? {
        iso.connect()
        iso.timeout = 2_000
        try {
            val aid = "1TIC.ICA".toByteArray()
            val (_, sel) = iso.apdu(0x00, 0xA4, 0x04, 0x00, aid.size, *aid.map { it.toInt() and 0xFF }.toIntArray(), 0x00)
            if (sel != 0x9000 && (sel shr 8) != 0x61) return null
            var (data, sw) = iso.apdu(0x00, 0x7C, 0x00, 0x09, 0x00)
            if ((sw shr 8) == 0x6C) { val r = iso.apdu(0x00, 0x7C, 0x00, 0x09, sw and 0xFF); data = r.first; sw = r.second }
            if (sw != 0x9000 || data.size < 11) return null
            var bal = ((data[8].toInt() and 0xFF) shl 16) or ((data[9].toInt() and 0xFF) shl 8) or (data[10].toInt() and 0xFF)
            if (bal and 0x800000 != 0) bal -= 0x1000000
            return bal.takeIf { it >= 0 } // the purse counts in cents ($33.00 = 3300, checked 2026-12-07)
        } finally { runCatching { iso.close() } }
    }

    /** Data item (the watch gets it even if it connects later); urgent: you're about to ride. */
    private fun sendToWatch(ctx: android.content.Context, cents: Int, ts: Long) {
        val req = com.google.android.gms.wearable.PutDataMapRequest.create(CARD_PATH).apply {
            dataMap.putInt("cents", cents)
            dataMap.putLong("ts", ts)
        }.asPutDataRequest().setUrgent()
        val pesos = "$%.2f".format(cents / 100.0)
        com.google.android.gms.wearable.Wearable.getDataClient(ctx).putDataItem(req)
            .addOnSuccessListener { _result.value = "Saldo leído: $pesos · enviado al reloj" }
            .addOnFailureListener {
                Log.w(TAG, "data layer: ${it.message}")
                lastSent = null
                // No Wear OS watch (the Amazfit asks over 127.0.0.1 instead): not an error.
                _result.value = "Saldo leído: $pesos · listo para tu Amazfit (30 min)"
            }
    }

    const val CARD_PATH = "/metro/card"

    private fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it) }

    private fun probe(tag: Tag): String = buildString {
        appendLine("Tecnologías: " + tag.techList.joinToString { it.substringAfterLast('.') })
        appendLine("UID: ${tag.id.size} bytes")
        NfcA.get(tag)?.let { appendLine("NfcA: ATQA ${hex(it.atqa)} · SAK %02X".format(it.sak)) }
        IsoDep.get(tag)?.let {
            appendLine(desfire(it))
            appendLine(calypso(it))
        }
        MifareClassic.get(tag)?.let { appendLine(classic(it)) }
    }

    // ---------- MIFARE DESFire (native commands wrapped in ISO 7816: CLA 90) ----------
    private class Resp(val data: ByteArray, val sw2: Int) { val ok get() = sw2 == 0x00; val more get() = sw2 == 0xAF }

    private fun IsoDep.cmd(ins: Int, data: ByteArray = ByteArray(0)): Resp {
        val apdu = byteArrayOf(0x90.toByte(), ins.toByte(), 0, 0) +
            (if (data.isNotEmpty()) byteArrayOf(data.size.toByte()) + data else ByteArray(0)) + byteArrayOf(0)
        val r = transceive(apdu)
        if (r.size < 2) return Resp(ByteArray(0), -1)
        val sw1 = r[r.size - 2].toInt() and 0xFF
        val sw2 = r[r.size - 1].toInt() and 0xFF
        return Resp(r.copyOfRange(0, r.size - 2), if (sw1 == 0x91) sw2 else 0x100 + sw1)
    }

    private fun desfire(iso: IsoDep): String = buildString {
        iso.connect()
        iso.timeout = 2_000
        try {
            appendLine("IsoDep: historical ${iso.historicalBytes?.let { hex(it) } ?: "-"}")
            // GetVersion: three frames (hardware, software, production); the last has the serial (not shown).
            var v = iso.cmd(0x60)
            if (!v.ok && !v.more) { append("No responde a comandos DESFire (sw ${"%X".format(v.sw2)})"); return@buildString }
            val hw = v.data
            v = iso.cmd(0xAF); val sw = v.data
            iso.cmd(0xAF)
            if (hw.size >= 7) appendLine("DESFire: hw tipo %02X sub %02X v%d.%d · tamaño %02X".format(hw[1], hw[2], hw[3], hw[4], hw[5]))
            if (sw.size >= 5) appendLine("  software v%d.%d".format(sw[3], sw[4]))
            val apps = iso.cmd(0x6A)
            if (!apps.ok) { append("Lista de aplicaciones: protegida (sw ${"%X".format(apps.sw2)})"); return@buildString }
            val aids = apps.data.toList().chunked(3).map { it.toByteArray() }
            appendLine("Aplicaciones: ${aids.size} → ${aids.joinToString { hex(it) }}")
            for (aid in aids.take(6)) {
                if (!iso.cmd(0x5A, aid).ok) { appendLine(" ${hex(aid)}: no se pudo seleccionar"); continue }
                val files = iso.cmd(0x6F)
                if (!files.ok) { appendLine(" ${hex(aid)}: archivos protegidos (sw ${"%X".format(files.sw2)})"); continue }
                for (f in files.data) {
                    val st = iso.cmd(0xF5, byteArrayOf(f))
                    if (!st.ok || st.data.size < 4) { appendLine(" ${hex(aid)}/%02X: sin datos".format(f)); continue }
                    val type = st.data[0].toInt()
                    // Access rights (2 bytes, little endian): read | write | read&write | change. 0xE = free.
                    val ar = (st.data[2].toInt() and 0xFF) or ((st.data[3].toInt() and 0xFF) shl 8)
                    val read = (ar shr 12) and 0xF
                    val rw = (ar shr 4) and 0xF
                    val free = read == 0xE || rw == 0xE
                    val kind = when (type) { 0 -> "datos"; 1 -> "datos respaldo"; 2 -> "VALOR"; 3 -> "registro"; 4 -> "registro cíclico"; else -> "tipo $type" }
                    var line = " ${hex(aid)}/%02X: $kind · lectura ${if (free) "LIBRE" else "con llave %X".format(read)}".format(f)
                    if (free && type == 2) {
                        val value = iso.cmd(0x6C, byteArrayOf(f))
                        if (value.ok && value.data.size >= 4) {
                            val n = (value.data[0].toInt() and 0xFF) or ((value.data[1].toInt() and 0xFF) shl 8) or
                                ((value.data[2].toInt() and 0xFF) shl 16) or ((value.data[3].toInt() and 0xFF) shl 24)
                            line += " → valor $n (¿centavos? = $${"%.2f".format(n / 100.0)})"
                        }
                    }
                    appendLine(line)
                }
            }
        } finally { runCatching { iso.close() } }
    }

    // ---------- Calypso (ISO 14443-B transport cards): SELECT + READ RECORD, no keys ----------
    private fun IsoDep.apdu(vararg b: Int): Pair<ByteArray, Int> {
        val r = transceive(ByteArray(b.size) { b[it].toByte() })
        if (r.size < 2) return ByteArray(0) to 0
        return r.copyOfRange(0, r.size - 2) to (((r[r.size - 2].toInt() and 0xFF) shl 8) or (r[r.size - 1].toInt() and 0xFF))
    }

    private fun calypso(iso: IsoDep): String = buildString {
        iso.connect()
        iso.timeout = 2_000
        try {
            // Known Calypso application names; and the master file as a fallback.
            val aids = listOf("1TIC.ICA", "3MTR.ICA", "2MPP.ICA").map { it.toByteArray() } +
                listOf(byteArrayOf(0xA0.toByte(), 0, 0, 0x04, 0x04, 0x01, 0x25, 0x09, 0x01, 0x01))
            var selected = false
            for (cla in listOf(0x00, 0x94)) {
                for (aid in aids) {
                    val (fci, sw) = iso.apdu(cla, 0xA4, 0x04, 0x00, aid.size, *aid.map { it.toInt() and 0xFF }.toIntArray(), 0x00)
                    if (sw == 0x9000 || (sw shr 8) == 0x61) {
                        appendLine("Calypso: aplicación «${String(aid).takeIf { aid[0] > 0x20 } ?: hex(aid)}» (CLA %02X) · FCI ${fci.size} bytes".format(cla))
                        selected = true; break
                    }
                }
                if (selected) break
            }
            if (!selected) {
                val (_, sw) = iso.apdu(0x00, 0xA4, 0x00, 0x00, 0x02, 0x3F, 0x00, 0x00)
                appendLine("Calypso: ninguna aplicación conocida; archivo maestro sw %04X".format(sw))
            }
            // Stored Value purse: SV Get only READS the balance (reload/debit would need the operator's key).
            for (p2 in listOf(0x09, 0x07)) { // 09 = last debit, 07 = last reload
                val (sv, sw) = iso.apdu(0x00, 0x7C, 0x00, p2, 0x00)
                val (data, ok) = if ((sw shr 8) == 0x6C) iso.apdu(0x00, 0x7C, 0x00, p2, sw and 0xFF) else sv to sw
                if (ok == 0x9000 && data.size >= 11) {
                    // KVC(1) TNum(2) SigLo(3) Challenge(2) Balance(3, signed) …
                    var bal = ((data[8].toInt() and 0xFF) shl 16) or ((data[9].toInt() and 0xFF) shl 8) or (data[10].toInt() and 0xFF)
                    if (bal and 0x800000 != 0) bal -= 0x1000000
                    appendLine("SALDO (SV Get %02X): $bal → $${"%.2f".format(bal / 100.0)} · ${data.size} bytes".format(p2))
                } else appendLine("SV Get %02X: sw %04X".format(p2, ok))
            }
            // READ RECORD #1 of each short file (SFI 1..31): only the ones the card lets read freely.
            for (cla in listOf(0x00, 0x94)) {
                var any = false
                for (sfi in 1..31) {
                    val (data, sw) = iso.apdu(cla, 0xB2, 0x01, (sfi shl 3) or 0x04, 0x00)
                    if (sw == 0x9000 && data.isNotEmpty()) {
                        any = true
                        appendLine(" SFI %02X (CLA %02X): ${data.size} bytes · ${hex(data)}".format(sfi, cla))
                    } else if ((sw shr 8) == 0x6C) { // wrong length: card tells the right one
                        val (d2, sw2) = iso.apdu(cla, 0xB2, 0x01, (sfi shl 3) or 0x04, sw and 0xFF)
                        if (sw2 == 0x9000) { any = true; appendLine(" SFI %02X (CLA %02X): ${d2.size} bytes · ${hex(d2)}".format(sfi, cla)) }
                    }
                }
                if (any) break else appendLine(" Con CLA %02X no se leyó ningún registro".format(cla))
            }
        } finally { runCatching { iso.close() } }
    }

    // ---------- MIFARE Classic: only the public factory key ----------
    private fun classic(m: MifareClassic): String = buildString {
        m.connect()
        try {
            appendLine("MIFARE Classic: ${m.sectorCount} sectores, ${m.size} bytes")
            val open = (0 until m.sectorCount).filter { s ->
                runCatching { m.authenticateSectorWithKeyA(s, MifareClassic.KEY_DEFAULT) }.getOrDefault(false)
            }
            append("Sectores con la llave de fábrica: ${if (open.isEmpty()) "ninguno (todos protegidos)" else open.joinToString()}")
        } finally { runCatching { m.close() } }
    }
}
