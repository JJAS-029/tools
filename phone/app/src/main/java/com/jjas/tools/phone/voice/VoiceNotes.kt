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
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in ok }
    }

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

    /** WhatsApp posted «🎤 Mensaje de voz» from [from]: find the file (it may take a moment) and play it. */
    fun onVoiceNote(ctx: Context, from: String, postedAt: Long) {
        app = ctx.applicationContext
        if (!prefs(ctx).getBoolean("enabled", true)) return
        if (!headphones(ctx)) { Log.i(TAG, "nota de voz sin audífonos: no suena"); return }
        if (!filesAccess()) { _ui.value = _ui.value.copy(status = "Falta el acceso a archivos"); return }
        fun attempt(n: Int) {
            val f = newest(postedAt - 90_000)
            if (f != null && f.absolutePath != lastFile) { remember(ctx, f, from); play(ctx, f, from); return }
            if (n < 6) main.postDelayed({ attempt(n + 1) }, 1500) else Log.i(TAG, "no encontré el audio de $from")
        }
        main.post { attempt(0) }
    }

    private fun remember(ctx: Context, f: File, from: String) {
        lastFile = f.absolutePath; lastFrom = from; lastTs = f.lastModified()
        prefs(ctx).edit().putString("file", lastFile).putString("from", from).putLong("ts", lastTs).apply()
    }

    /** The watch's «Repetir última». */
    fun replay(): Boolean {
        val ctx = app ?: return false
        val f = File(lastFile)
        if (lastFile.isEmpty() || !f.exists()) return false
        main.post { play(ctx, f, lastFrom) }
        return true
    }

    fun stop() = main.post {
        tts?.stop()
        player?.runCatching { stop(); release() }
        player = null
        release()
        _ui.value = _ui.value.copy(playing = false)
    }

    private fun play(ctx: Context, f: File, from: String) {
        player?.runCatching { stop(); release() }
        player = null
        val am = ctx.getSystemService(AudioManager::class.java)
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attrs).build().also { am?.requestAudioFocus(it) }
        _ui.value = _ui.value.copy(playing = true, status = "Nota de ${from.ifEmpty { "WhatsApp" }}")
        val startAudio: () -> Unit = {
            main.post {
                runCatching {
                    player = MediaPlayer().apply {
                        setAudioAttributes(attrs)
                        setDataSource(f.absolutePath)
                        setOnCompletionListener { stop() }
                        setOnErrorListener { _, _, _ -> stop(); true }
                        prepare(); start()
                    }
                }.onFailure { Log.w(TAG, "play: ${it.message}"); stop() }
            }
            Unit
        }
        speak(ctx, "Nota de ${from.ifEmpty { "WhatsApp" }}", startAudio)
    }

    /** A short «Nota de Mamá» first; if the voice isn't ready, straight to the audio. */
    private fun speak(ctx: Context, text: String, then: () -> Unit) {
        val t = tts
        if (t != null && ttsReady) {
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { then() }
                @Deprecated("old API") override fun onError(id: String?) { then() }
            })
            t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nota")
            return
        }
        tts = TextToSpeech(ctx.applicationContext) { st ->
            ttsReady = st == TextToSpeech.SUCCESS
            if (ttsReady) { tts?.language = Locale("es", "MX"); speak(ctx, text, then) } else then()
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
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != "com.whatsapp" && sbn.packageName != "com.whatsapp.w4b") return
        val n = sbn.notification ?: return
        if (n.flags and android.app.Notification.FLAG_GROUP_SUMMARY != 0) return
        val ex = n.extras ?: return
        val text = ex.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString() ?: return
        if (!(text.contains("Mensaje de voz", true) || text.contains("Voice message", true) || text.startsWith("🎤"))) return
        val from = ex.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString()?.substringBefore(" (")?.trim().orEmpty()
        VoiceNotes.load(this)
        VoiceNotes.onVoiceNote(this, from, sbn.postTime)
    }
}
