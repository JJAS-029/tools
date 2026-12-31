package com.jjas.tools.phone.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * WhatsApp voice notes in your ears: when one arrives and headphones are connected, it says who
 * it's from and plays it (Spotify pauses and comes back). Without headphones it does nothing, so a
 * note is never played out loud by accident. Only reads the voice notes you RECEIVE (WhatsApp keeps
 * them in Android/media/…/WhatsApp Voice Notes); never the ones you send, nothing else of WhatsApp.
 * The Bip Max asks here (127.0.0.1:4790/nota…) to repeat the last one or stop it.
 */
object VoiceNotes {
    private const val TAG = "VoiceNotes"
    private const val PREFS = "voice"

    data class Ui(val enabled: Boolean = true, val status: String = "", val playing: Boolean = false)

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var app: Context? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    @Volatile private var lastFile: String = ""
    @Volatile private var lastFrom: String = ""
    @Volatile private var lastTs: Long = 0

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        app = ctx.applicationContext
        val p = prefs(ctx)
        lastFile = p.getString("file", "") ?: ""
        lastFrom = p.getString("from", "") ?: ""
        lastTs = p.getLong("ts", 0)
        _ui.value = _ui.value.copy(enabled = p.getBoolean("enabled", true))
    }

    fun setEnabled(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("enabled", on).apply()
        _ui.value = _ui.value.copy(enabled = on, status = if (on) "Activado: suenan con audífonos" else "Apagado")
        if (!on) stop()
    }

    /** Bluetooth or wired headphones right now (a speaker or the car don't count). */
    fun headphones(ctx: Context): Boolean {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return false
        val ok = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET,
        )
        val outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter { it.type in ok }
        if (outs.isEmpty()) return false
        // Bluetooth «A2DP» is also a speaker or the car: with the Bluetooth permission, only real headphones count (audit 2026-12-30)
        if (outs.all { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP } && !btHeadphones(ctx)) return false
        return true
    }

    /** A connected Bluetooth audio device that is headphones/headset (not speaker, not car). Unknown (no permission) → true. */
    private fun btHeadphones(ctx: Context): Boolean = runCatching {
        if (ctx.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != android.content.pm.PackageManager.PERMISSION_GRANTED) return true
        val bt = ctx.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter ?: return true
        val head = run {
            setOf(android.bluetooth.BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET, android.bluetooth.BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
                android.bluetooth.BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE, android.bluetooth.BluetoothClass.Device.AUDIO_VIDEO_UNCATEGORIZED)
        }
        val audio = bt.bondedDevices.orEmpty().filter { d ->
            d.bluetoothClass?.majorDeviceClass == android.bluetooth.BluetoothClass.Device.Major.AUDIO_VIDEO &&
                runCatching { d.javaClass.getMethod("isConnected").invoke(d) as Boolean }.getOrDefault(true)
        }
        audio.isEmpty() || audio.any { it.bluetoothClass?.deviceClass in head }
    }.getOrDefault(true)

    fun filesAccess() = Environment.isExternalStorageManager()

    fun listenerAccess(ctx: Context): Boolean {
        val s = android.provider.Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: ""
        return s.contains(ctx.packageName + "/")
    }

    private fun dir() = File(Environment.getExternalStorageDirectory(),
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes")

    /** The newest received note (the week folders, not «Sent»), modified after [since]. */
    private fun newest(since: Long): File? {
        val weeks = dir().listFiles { f -> f.isDirectory && f.name != "Sent" }?.sortedByDescending { it.lastModified() }?.take(2) ?: return null
        return weeks.flatMap { w -> w.listFiles { f -> f.isFile && f.name.endsWith(".opus") }?.toList() ?: emptyList() }
            .filter { it.lastModified() >= since }
            .maxByOrNull { it.lastModified() }
    }

    /** Each play/stop bumps it: callbacks of an older play (voice, audio) see it changed and do nothing. */
    @Volatile private var seq = 0
    private val io = java.util.concurrent.Executors.newSingleThreadExecutor()

    /** WhatsApp posted «🎤 Mensaje de voz» from [from]: find the file (it may take a moment) and play it. */
    fun onVoiceNote(ctx: Context, from: String, postedAt: Long) {
        app = ctx.applicationContext
        if (!prefs(ctx).getBoolean("enabled", true)) return
        if (!headphones(ctx)) { Log.i(TAG, "nota de voz sin audífonos: no suena"); return }
        if (!filesAccess()) { _ui.value = _ui.value.copy(status = "Falta el acceso a archivos"); return }
        fun attempt(n: Int) {
            io.execute { // the folder is read off the main thread
                val f = newest(postedAt - 90_000)
                main.post {
                    if (f != null && f.absolutePath != lastFile) { remember(ctx, f, from); play(ctx, f, from) }
                    else if (n < 6) main.postDelayed({ attempt(n + 1) }, 1500)
                    else Log.i(TAG, "no encontré el audio de la nota")
                }
            }
        }
        attempt(0)
    }

    private fun remember(ctx: Context, f: File, from: String) {
        lastFile = f.absolutePath; lastFrom = from; lastTs = f.lastModified()
        prefs(ctx).edit().putString("file", lastFile).putString("from", from).putLong("ts", lastTs).apply()
    }

    /** The watch's «Repetir última»: "ok", "sin_nota" or "sin_audifonos" (never out loud). */
    fun replay(): String {
        val ctx = app ?: return "sin_nota"
        // The newest note in WhatsApp's folder, even one the listener missed (then without the name)
        val known = File(lastFile).takeIf { lastFile.isNotEmpty() && it.exists() }
        val newer = runCatching { newest(0) }.getOrNull()
        val f = if (newer != null && (known == null || newer.lastModified() > known.lastModified())) newer else known
        if (f == null) return "sin_nota"
        if (!headphones(ctx)) return "sin_audifonos"
        val from = if (f.path == known?.path) lastFrom else ""
        _ui.value = _ui.value.copy(playing = true) // the answer to the watch already says it's playing
        main.post { play(ctx, f, from) }
        return "ok"
    }

    fun stop() {
        seq++
        _ui.value = _ui.value.copy(playing = false) // right away, for the watch's answer
        main.post { halt() }
    }

    /** Stops the voice and the audio and gives the audio back (Spotify resumes). */
    private fun halt() {
        tts?.stop()
        player?.runCatching { stop(); release() }
        player = null
        release()
    }

    /** Says a short text in the headphones (bank notices). Never out loud, never in a call, never over a note. */
    fun say(ctx: Context, text: String) {
        main.post {
            val inCall = ctx.getSystemService(AudioManager::class.java)?.mode.let { it != null && it != AudioManager.MODE_NORMAL }
            if (!headphones(ctx) || inCall || player != null || _ui.value.playing) return@post
            val my = ++seq
            halt()
            val am = ctx.getSystemService(AudioManager::class.java)
            val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).build().also { am?.requestAudioFocus(it) }
            speak(ctx, text, my) { main.post { if (my == seq) halt() } }
        }
    }

    private fun play(ctx: Context, f: File, from: String) {
        // Headphones may have gone while the file was being found: never out loud
        // …and not during a call
        val inCall = ctx.getSystemService(AudioManager::class.java)?.mode.let { it != null && it != AudioManager.MODE_NORMAL }
        if (!headphones(ctx) || inCall) { _ui.value = _ui.value.copy(playing = false); return }
        val my = ++seq
        halt()
        val am = ctx.getSystemService(AudioManager::class.java)
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attrs).build().also { am?.requestAudioFocus(it) }
        _ui.value = _ui.value.copy(playing = true, status = "Nota de ${from.ifEmpty { "WhatsApp" }}")
        val done = { main.post { if (my == seq) { halt(); _ui.value = _ui.value.copy(playing = false) } } }
        val startAudio: () -> Unit = {
            main.post {
                if (my != seq || !headphones(ctx)) { if (my == seq) done(); return@post }
                runCatching {
                    player = MediaPlayer().apply {
                        setAudioAttributes(attrs)
                        setWakeMode(ctx, android.os.PowerManager.PARTIAL_WAKE_LOCK) // a long note isn't cut with the screen off
                        setDataSource(f.absolutePath)
                        setOnCompletionListener { done() }
                        setOnErrorListener { _, _, _ -> done(); true }
                        prepare(); start()
                    }
                }.onFailure { Log.w(TAG, "play: ${it.message}"); done() }
            }
            Unit
        }
        speak(ctx, "Nota de ${from.ifEmpty { "WhatsApp" }}", my, startAudio)
    }

    /** A short «Nota de Mamá» first; if the voice isn't ready, straight to the audio. */
    private fun speak(ctx: Context, text: String, my: Int, then: () -> Unit) {
        if (my != seq) return
        val t = tts
        if (t != null && ttsReady) {
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { if (my == seq) then() }
                @Deprecated("old API") override fun onError(id: String?) { if (my == seq) then() }
            })
            t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nota")
            return
        }
        tts = TextToSpeech(ctx.applicationContext) { st ->
            ttsReady = st == TextToSpeech.SUCCESS
            main.post {
                if (my != seq) return@post
                if (ttsReady) { tts?.language = Locale("es", "MX"); speak(ctx, text, my, then) } else then()
            }
        }
    }

    private fun release() {
        val am = app?.getSystemService(AudioManager::class.java)
        focus?.let { am?.abandonAudioFocusRequest(it) }
        focus = null
    }

    /** What the watch shows. */
    fun json(): String {
        val ctx = app
        return JSONObject()
            .put("ok", true)
            .put("enabled", _ui.value.enabled)
            .put("headphones", ctx != null && headphones(ctx))
            .put("access", ctx != null && filesAccess() && listenerAccess(ctx))
            .put("playing", _ui.value.playing)
            .put("from", lastFrom)
            .put("ts", lastTs)
            .put("has", lastFile.isNotEmpty() && File(lastFile).exists())
            .toString()
    }
}

/** Reads only WhatsApp's notifications, only to know «a voice note from X just arrived». */
class VoiceNoteListener : NotificationListenerService() {
    /** Android keeps this alive (also after a reboot): it also wakes the local server the watch talks to. */
    override fun onListenerConnected() {
        com.jjas.tools.phone.metro.BalanceServer.start(this)
        VoiceNotes.load(this)
        BankNotes.load(this)
        // Headphones on: a morning/night summary that is waiting gets read (a few seconds for the audio to switch)
        if (audioCb == null) audioCb = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out android.media.AudioDeviceInfo>?) {
                main.postDelayed({
                    if (VoiceNotes.headphones(this@VoiceNoteListener)) {
                        com.jjas.tools.phone.brief.Brief.readEarBattery(this@VoiceNoteListener) // their battery, for «Hoy»
                        com.jjas.tools.phone.brief.Brief.onHeadphones(this@VoiceNoteListener)
                    }
                }, 4_000)
            }
        }.also { getSystemService(android.media.AudioManager::class.java)?.registerAudioDeviceCallback(it, main) }
    }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var audioCb: android.media.AudioDeviceCallback? = null

    override fun onListenerDisconnected() {
        audioCb?.let { getSystemService(android.media.AudioManager::class.java)?.unregisterAudioDeviceCallback(it) }
        audioCb = null
    }

    // WhatsApp puts invisible direction marks (U+200E…) around the line: drop them before matching
    private val INVISIBLE = Regex("""[\p{Cf}\uFE0F]""")
    private val VOICE_LINE = Regex("""(^|:\s*)(🎤\s*)?(Mensaje de voz|Nota de voz|Voice message)(\s*\(\d+(:\d+)+\))?\s*$""", RegexOption.IGNORE_CASE)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName in BankNotes.BANKS) {
            val n = sbn.notification ?: return
            if (n.flags and android.app.Notification.FLAG_GROUP_SUMMARY != 0) return
            val ex = n.extras ?: return
            val title = ex.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
            val text = (ex.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(android.app.Notification.EXTRA_TEXT))?.toString().orEmpty()
            BankNotes.onPosted(this, sbn.packageName, title, text, sbn.postTime)
            return
        }
        if (sbn.packageName != "com.whatsapp") return
        val n = sbn.notification ?: return
        if (n.flags and android.app.Notification.FLAG_GROUP_SUMMARY != 0) return
        val ex = n.extras ?: return
        val text = ex.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString() ?: return
        // Only the «🎤 Mensaje de voz (0:12)» line (also «Ana: …» in groups), not a text that mentions it
        val clean = INVISIBLE.replace(text, "").trim()
        if (!VOICE_LINE.containsMatchIn(clean)) {
            // Shape only (letters → «a», digits → «0»), never the words, to see why a voice note didn't match
            if (debug(this) && (clean.contains("voz", true) || clean.contains("voice", true)))
                Log.i("VoiceNotes", "no parece nota de voz: " + clean.replace(Regex("""\p{L}"""), "a").replace(Regex("""\d"""), "0").take(60) +
                    " " + text.filter { !it.isLetterOrDigit() && it != ' ' }.map { "U+%04X".format(it.code) }.distinct().joinToString(","))
            return
        }
        val from = ex.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString()?.substringBefore(" (")?.trim().orEmpty()
        VoiceNotes.load(this)
        VoiceNotes.onVoiceNote(this, from, sbn.postTime)
    }
}

/** Debuggable build (the one installed by adb): only there the diagnostic lines go to the log. */
internal fun debug(ctx: Context) = ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
