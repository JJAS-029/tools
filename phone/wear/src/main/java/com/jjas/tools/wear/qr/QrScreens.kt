package com.jjas.tools.wear.qr

import android.app.Activity
import android.app.RemoteInput
import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.input.RemoteInputIntentHelper
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.jjas.tools.wear.ui.Tone
import com.jjas.tools.wear.ui.ToolList
import com.jjas.tools.wear.ui.action
import com.jjas.tools.wear.ui.header
import com.jjas.tools.wear.ui.info
import com.jjas.tools.wear.ui.longBuzz
import kotlinx.coroutines.delay

/** Saved QRs, only on the watch (prefs; the app has allowBackup=false). */
object QrRepo {
    private lateinit var prefs: SharedPreferences
    var items by mutableStateOf<List<QrItem>>(emptyList())
        private set

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences("qr", Context.MODE_PRIVATE)
        items = qrListFromJson(prefs.getString("items", null))
    }

    fun add(q: QrItem) = save(items + q)
    fun remove(i: Int) = save(items.filterIndexed { j, _ -> j != i })
    fun rename(i: Int, name: String) = save(items.mapIndexed { j, q -> if (j == i) q.copy(name = name) else q })
    private fun save(l: List<QrItem>) {
        items = l
        prefs.edit().putString("items", qrListJson(l)).apply()
    }
}

private val TYPE_ICONS = mapOf(
    QrType.WHATSAPP to Icons.Rounded.Contacts, QrType.CLABE to Icons.Rounded.Payments,
    QrType.WIFI to Icons.Rounded.Wifi, QrType.CONTACT to Icons.Rounded.Contacts, QrType.TEXT to Icons.Rounded.Link,
)

/** Your QRs: tap to show it, hold to delete it. */
@Composable
fun QrListScreen(onShow: (Int) -> Unit, onAdd: () -> Unit, onEdit: (Int) -> Unit = {}) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { QrRepo.init(ctx) }
    ToolList { spec ->
        header(spec, "QR")
        if (QrRepo.items.isEmpty()) info(spec, "Aún no tienes QR", "Agrega tu WhatsApp, CLABE, Wi‑Fi…")
        QrRepo.items.forEachIndexed { i, q ->
            action(spec, q.name, qrHint(q), TYPE_ICONS[q.type] ?: Icons.Rounded.QrCode2, Tone.TONAL,
                onLongClick = { onEdit(i) }) { onShow(i) }
        }
        action(spec, "Agregar QR", "Tus datos se quedan solo en el reloj", Icons.Rounded.Add, Tone.FILLED) { onAdd() }
        if (QrRepo.items.isNotEmpty()) info(spec, "Tip", "Mantén un QR para renombrarlo o borrarlo")
    }
}

private const val KEY_FIELD = "field"

/** Pick a type, then type (or dictate) each field; the QR is checked before saving. */
@Composable
fun QrAddScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { QrRepo.init(ctx) }
    var type by remember { mutableStateOf<QrType?>(null) }
    var values by remember { mutableStateOf<List<String>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }

    fun askField(t: QrType, i: Int, launch: (android.content.Intent) -> Unit) {
        val label = if (i < t.fields.size) t.fields[i] else "Nombre para verlo en el reloj"
        val ri = RemoteInput.Builder(KEY_FIELD).setLabel(label).build()
        launch(RemoteInputIntentHelper.createActionRemoteInputIntent().also { RemoteInputIntentHelper.putRemoteInputsExtra(it, listOf(ri)) })
    }

    lateinit var next: (android.content.Intent) -> Unit
    val typer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val t = type ?: return@rememberLauncherForActivityResult
        val text = r.data?.let { RemoteInput.getResultsFromIntent(it) }?.getCharSequence(KEY_FIELD)?.toString()
        if (text == null) return@rememberLauncherForActivityResult // cancelled: stays on this step
        values = values + text
        if (values.size < t.fields.size) { askField(t, values.size, next); return@rememberLauncherForActivityResult }
        if (values.size == t.fields.size) {
            // Check it can be made before asking for the name.
            val check = qrPayload(QrItem("", t, values))
            if (check.isFailure) { error = check.exceptionOrNull()?.message; values = emptyList(); return@rememberLauncherForActivityResult }
            askField(t, values.size, next)
            return@rememberLauncherForActivityResult
        }
        // Last one: the name (empty → the type's name).
        QrRepo.add(QrItem(text.trim().ifEmpty { t.label }, t, values.dropLast(1)))
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        Toast.makeText(ctx, "QR guardado", Toast.LENGTH_SHORT).show()
        onDone()
    }
    next = { typer.launch(it) }

    ToolList { spec ->
        header(spec, "Nuevo QR")
        error?.let { info(spec, it, "Vuelve a intentarlo") }
        val t = type
        if (t != null && values.isEmpty() && error != null) {
            action(spec, "Corregir ${t.label}", null, Icons.Rounded.Edit, Tone.FILLED) {
                error = null; askField(t, 0, next)
            }
        }
        QrType.entries.forEach { qt ->
            action(spec, qt.label, qt.fields.joinToString(" · "), TYPE_ICONS[qt] ?: Icons.Rounded.QrCode2, Tone.TONAL) {
                type = qt; values = emptyList(); error = null
                askField(qt, 0, next)
            }
        }
    }
}

/** Hold a QR: rename it or delete it (delete also needs a hold). */
@Composable
fun QrEditScreen(idx: Int, onDone: () -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { QrRepo.init(ctx) }
    val q = QrRepo.items.getOrNull(idx)
    val rename = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val text = r.data?.let { RemoteInput.getResultsFromIntent(it) }?.getCharSequence(KEY_FIELD)?.toString()?.trim()
        if (!text.isNullOrEmpty()) {
            QrRepo.rename(idx, text)
            Toast.makeText(ctx, "Ahora se llama «$text»", Toast.LENGTH_SHORT).show()
        }
    }
    ToolList { spec ->
        if (q == null) { info(spec, "Ya no existe", ""); return@ToolList }
        header(spec, q.name)
        info(spec, qrHint(q), q.type.label)
        action(spec, "Renombrar", "Por ejemplo «CLABE Mercado Pago»", Icons.Rounded.Edit, Tone.FILLED) {
            val ri = RemoteInput.Builder(KEY_FIELD).setLabel("Nuevo nombre").build()
            rename.launch(RemoteInputIntentHelper.createActionRemoteInputIntent().also { RemoteInputIntentHelper.putRemoteInputsExtra(it, listOf(ri)) })
        }
        action(spec, "Borrar", "Mantén presionado", Icons.Rounded.Delete, Tone.VARIANT,
            onLongClick = {
                QrRepo.remove(idx)
                longBuzz(ctx)
                Toast.makeText(ctx, "${q.name}: borrado", Toast.LENGTH_SHORT).show()
                onDone()
            }) { Toast.makeText(ctx, "Mantén presionado para borrarlo", Toast.LENGTH_SHORT).show() }
    }
}

/** Full screen, black on white, brightness up; tap for the next one. */
@Composable
fun QrShowScreen(start: Int) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { QrRepo.init(ctx) }
    var idx by remember { mutableIntStateOf(start) }
    val items = QrRepo.items
    val q = items.getOrNull(idx)
    val payload = q?.let { qrPayload(it) }
    val matrix = remember(payload?.getOrNull()) { payload?.getOrNull()?.let { encodeQr(it) } }

    // Brightness up and screen on only while it's visible and has a QR, 30 s (a tap restarts it).
    // Tied to the lifecycle: going home or covering the screen restores it at once (battery audit 6, H1).
    val view = LocalView.current
    var taps by remember { mutableIntStateOf(0) }
    com.jjas.tools.wear.ui.WhileVisible(idx, taps, matrix != null) {
        if (matrix == null) return@WhileVisible
        val w = (view.context as? Activity)?.window ?: return@WhileVisible
        val old = w.attributes.screenBrightness
        view.keepScreenOn = true
        w.attributes = w.attributes.apply { screenBrightness = 1f }
        try { delay(30_000) } finally {
            view.keepScreenOn = false
            w.attributes = w.attributes.apply { screenBrightness = old }
        }
    }

    val px = LocalConfiguration.current.screenWidthDp
    // Black screen with a white square only around the QR (its quiet zone): far fewer lit pixels (H2).
    Box(
        Modifier.fillMaxSize().background(Color.Black).clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null,
        ) {
            taps++
            if (items.size > 1) { idx = (idx + 1) % items.size; longBuzzShort(ctx) }
        },
        contentAlignment = Alignment.Center,
    ) {
        when {
            q == null -> Text("Sin QR", color = Color.White)
            matrix == null -> Text(payload?.exceptionOrNull()?.message ?: "No se pudo", color = Color.White,
                textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
            // Below the system clock and inside the circle: smaller title, QR and caption.
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 14.dp)) {
                Text(q.name, color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                Box(Modifier.padding(vertical = 4.dp).background(Color.White).padding(8.dp)) {
                    QrCanvas(matrix, Modifier.size((px * 0.5f).dp))
                }
                // What it is, in small letters (for whoever scans it, and to tell your CLABEs apart).
                Text(qrCaption(q), color = Color.LightGray, style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center)
                if (items.size > 1) Text("${idx + 1}/${items.size} · toca", color = Color.Gray,
                    style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

private fun longBuzzShort(ctx: Context) = runCatching {
    ctx.getSystemService(android.os.Vibrator::class.java)
        .vibrate(android.os.VibrationEffect.createPredefined(android.os.VibrationEffect.EFFECT_TICK))
}

private fun encodeQr(text: String): BitMatrix? = runCatching {
    val hints = mutableMapOf<EncodeHintType, Any>(
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        EncodeHintType.MARGIN to 1, // the white screen around it is the rest of the quiet zone
    )
    // UTF-8 adds an ECI marker that some phone scanners mishandle: only when there are accents/ñ.
    if (text.any { it.code > 127 }) hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
    QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
}.getOrNull()

@Composable
private fun QrCanvas(m: BitMatrix, modifier: Modifier) {
    Canvas(modifier) {
        val cell = size.minDimension / m.width
        for (y in 0 until m.height) for (x in 0 until m.width) {
            if (m.get(x, y)) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
        }
    }
}
