package com.jjas.tools.wear.qr

import org.json.JSONArray
import org.json.JSONObject

/**
 * QR codes shown on the watch: what each type encodes. Pure logic (org.json only) for
 * JUnit. The data (CLABE, phone, Wi-Fi password) is personal: it lives only in the
 * watch's prefs, never in the repo (it's public) nor in a backup (allowBackup=false).
 */
enum class QrType(val label: String, val fields: List<String>) {
    WHATSAPP("WhatsApp", listOf("Tu número (10 dígitos)")),
    CLABE("CLABE", listOf("CLABE (18 dígitos)", "Nombre del titular", "Banco")),
    WIFI("Wi‑Fi", listOf("Nombre de la red", "Contraseña")),
    CONTACT("Contacto", listOf("Nombre", "Teléfono")),
    TEXT("Texto o enlace", listOf("Texto o enlace")),
}

/** One saved QR: a name you see on the watch, its type and the values you typed. */
data class QrItem(val name: String, val type: QrType, val values: List<String>)

private fun digits(s: String) = s.filter { it.isDigit() }

/** Mexican mobile for WhatsApp/contacts: 10 digits → +52; already with 52 → as is. */
fun mxPhone(s: String): String? {
    val d = digits(s)
    return when {
        d.length == 10 -> "52$d"
        d.length == 12 && d.startsWith("52") -> d
        d.length == 13 && d.startsWith("521") -> "52" + d.substring(3) // old "521" mobile prefix
        else -> null
    }
}

/** CLABE: 18 digits with a check digit (weights 3,7,1 over the first 17). */
fun clabeValid(s: String): Boolean {
    val d = digits(s)
    if (d.length != 18 || d != s.filter { !it.isWhitespace() && it != '-' }) return false
    val w = intArrayOf(3, 7, 1)
    val sum = (0 until 17).sumOf { (d[it] - '0') * w[it % 3] % 10 }
    return (10 - sum % 10) % 10 == d[17] - '0'
}

/** Wi-Fi QR fields escape \ ; , : " (ZXing/Android convention). */
private fun wifiEscape(s: String) = s.replace(Regex("""([\\;,:"])"""), """\\$1""")

/** Fields you may leave empty (cancel the keyboard = skip): CLABE holder and bank, open Wi‑Fi password. */
fun isOptional(t: QrType, i: Int): Boolean = (t == QrType.CLABE && i >= 1) || (t == QrType.WIFI && i == 1)

/** Checks one field as soon as it's typed (null = fine), so a wrong digit doesn't cost the other fields. */
fun fieldError(t: QrType, i: Int, v: String): String? {
    val s = v.trim()
    if (s.isEmpty()) return if (isOptional(t, i)) null else "Este dato no puede ir vacío"
    return when {
        t == QrType.WHATSAPP -> if (mxPhone(s) == null) "El número debe tener 10 dígitos" else null
        t == QrType.CLABE && i == 0 -> if (!clabeValid(s)) "La CLABE no es válida: revisa los 18 dígitos" else null
        t == QrType.CONTACT && i == 1 -> if (mxPhone(s) == null) "El teléfono debe tener 10 dígitos" else null
        else -> null
    }
}

/** What goes inside the QR, or the reason it can't be made (shown on the watch). */
fun qrPayload(q: QrItem): Result<String> {
    val v = q.values.map { it.trim() }
    fun at(i: Int) = v.getOrElse(i) { "" }
    return when (q.type) {
        QrType.WHATSAPP -> mxPhone(at(0))?.let { Result.success("https://wa.me/$it") }
            ?: Result.failure(IllegalArgumentException("El número debe tener 10 dígitos"))
        QrType.CLABE -> if (!clabeValid(at(0))) Result.failure(IllegalArgumentException("La CLABE no es válida (revisa los 18 dígitos)"))
            else Result.success(buildString {
                append("CLABE: ").append(digits(at(0)))
                if (at(1).isNotEmpty()) append("\nTitular: ").append(at(1))
                if (at(2).isNotEmpty()) append("\nBanco: ").append(at(2))
            })
        QrType.WIFI -> if (at(0).isEmpty()) Result.failure(IllegalArgumentException("Falta el nombre de la red"))
            else Result.success(
                if (at(1).isEmpty()) "WIFI:T:nopass;S:${wifiEscape(at(0))};;"
                else "WIFI:T:WPA;S:${wifiEscape(at(0))};P:${wifiEscape(at(1))};;")
        QrType.CONTACT -> {
            val tel = mxPhone(at(1))
            if (at(0).isEmpty() || tel == null) Result.failure(IllegalArgumentException("Falta el nombre o el teléfono (10 dígitos)"))
            else Result.success("MECARD:N:${wifiEscape(at(0))};TEL:+$tel;;")
        }
        QrType.TEXT -> if (at(0).isEmpty()) Result.failure(IllegalArgumentException("Escribe el texto o enlace"))
            else Result.success(at(0))
    }
}

/** What the list shows under the name, without giving away the whole secret. */
fun qrHint(q: QrItem): String {
    val v0 = q.values.getOrElse(0) { "" }.trim()
    return when (q.type) {
        QrType.WHATSAPP -> "WhatsApp · ···${digits(v0).takeLast(4)}"
        QrType.CLABE -> "CLABE · ···${digits(v0).takeLast(4)}"
        QrType.WIFI -> "Wi‑Fi · $v0"
        QrType.CONTACT -> "Contacto · $v0"
        QrType.TEXT -> v0.take(28)
    }
}

/**
 * The small text under the QR: what it is, so whoever scans it knows (and you, when
 * you have several CLABEs). The CLABE goes complete and in groups of 4, easy to dictate.
 */
fun qrCaption(q: QrItem): String {
    val v = q.values.map { it.trim() }
    fun at(i: Int) = v.getOrElse(i) { "" }
    return when (q.type) {
        QrType.WHATSAPP -> "WhatsApp · escanea para escribirme"
        QrType.CLABE -> "Cuenta CLABE" + (if (at(2).isNotEmpty()) " · ${at(2)}" else "") +
            "\n" + digits(at(0)) // all 18 together, without spaces: easier to copy
        QrType.WIFI -> "Wi‑Fi · ${at(0)}"
        QrType.CONTACT -> "Contacto · ${at(0)}"
        QrType.TEXT -> linkHost(at(0))?.let { "Enlace · $it" } ?: "Texto"
    }
}

/** "https://jjas-029.github.io/x" → "jjas-029.github.io" (null if it isn't a link). */
fun linkHost(s: String): String? =
    Regex("""^https?://([^/?#]+)""", RegexOption.IGNORE_CASE).find(s.trim())?.groupValues?.get(1)?.removePrefix("www.")

fun qrListJson(l: List<QrItem>): String = JSONArray().apply {
    l.forEach { q -> put(JSONObject().put("n", q.name).put("t", q.type.name).put("v", JSONArray(q.values))) }
}.toString()

fun qrListFromJson(s: String?): List<QrItem> = runCatching {
    val a = JSONArray(s ?: return emptyList())
    (0 until a.length()).mapNotNull { i ->
        val o = a.getJSONObject(i)
        val t = runCatching { QrType.valueOf(o.getString("t")) }.getOrNull() ?: return@mapNotNull null
        val v = o.optJSONArray("v") ?: JSONArray()
        QrItem(o.getString("n"), t, (0 until v.length()).map { v.getString(it) })
    }
}.getOrDefault(emptyList())
