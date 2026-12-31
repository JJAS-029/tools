package com.jjas.tools.wear.desk

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The Permitir / Denegar buttons of the "Claude pide…" notification. */
class AnswerReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        val allow = intent.getBooleanExtra(EXTRA_ALLOW, false)
        ctx.getSystemService(NotificationManager::class.java).cancel(intent.getIntExtra(EXTRA_NOTIF, 0))
        DeskRepo.init(ctx)
        val pending = goAsync()
        scope.launch {
            DeskRepo.holdWifi() // «Avisarme» may be in a pause without Wi-Fi
            try {
                val r = withTimeoutOrNull(7_000) { DeskRepo.answer(id, allow) } ?: DeskRepo.Answer.OFFLINE
                withContext(Dispatchers.Main) {
                    Toast.makeText(ctx, answerText(r, allow), Toast.LENGTH_SHORT).show()
                }
            } finally {
                DeskRepo.releaseWifi()
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION = "com.jjas.tools.wear.ANSWER"
        const val EXTRA_ID = "id"
        const val EXTRA_ALLOW = "allow"
        const val EXTRA_NOTIF = "notif"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}

/** What the watch says after answering. */
fun answerText(r: DeskRepo.Answer, allow: Boolean): String = when (r) {
    DeskRepo.Answer.OK -> if (allow) "Permitido" else "Denegado"
    DeskRepo.Answer.BAD_TOKEN -> "Token incorrecto"
    DeskRepo.Answer.GONE -> "Ya no estaba pendiente"
    DeskRepo.Answer.OFFLINE -> "Sin conexión con la PC"
}
