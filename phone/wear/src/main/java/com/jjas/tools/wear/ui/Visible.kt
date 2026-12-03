package com.jjas.tools.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.jjas.tools.wear.desk.DeskRepo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation

/**
 * Runs [block] only while the screen is visible (RESUMED). When the watch screen turns
 * off the block is cancelled, and it starts again when the screen comes back. Use it
 * for every loop that polls, animates or keeps something on (battery rule U1/R1).
 */
@Composable
fun WhileVisible(vararg keys: Any?, block: suspend CoroutineScope.() -> Unit) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, *keys) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED, block) }
}

/** Keeps the Wi-Fi requested only while the screen is visible (battery rule R2). */
@Composable
fun HoldWifiWhileVisible(enabled: Boolean = true) {
    WhileVisible(enabled) {
        if (!enabled) return@WhileVisible
        DeskRepo.holdWifi()
        try { awaitCancellation() } finally { DeskRepo.releaseWifi() }
    }
}
