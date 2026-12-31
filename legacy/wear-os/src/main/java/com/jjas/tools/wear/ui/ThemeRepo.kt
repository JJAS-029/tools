package com.jjas.tools.wear.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

/**
 * The app's colors: from the watch face when the watch offers them, otherwise from the
 * phone's wallpaper (Material You), so watch and phone look like one app. The background
 * stays black (AMOLED). Status colors, Claude/Gemini and Metro lines don't change.
 */
object ThemeRepo {
    const val PATH = "/theme/colors"
    var scheme by mutableStateOf<ColorScheme?>(null)
        private set

    fun init(ctx: Context) {
        if (scheme != null) return
        val s = ctx.applicationContext.getSharedPreferences("theme", Context.MODE_PRIVATE).getString("colors", null) ?: return
        runCatching { scheme = build(s.split(',').map { it.toInt() }.toIntArray()) }
    }

    fun save(ctx: Context, c: IntArray) {
        ctx.applicationContext.getSharedPreferences("theme", Context.MODE_PRIVATE).edit()
            .putString("colors", c.joinToString(",")).apply()
        runCatching { scheme = build(c) }
    }

    /** Same order as the phone's ThemeSync. */
    private fun build(c: IntArray): ColorScheme? {
        if (c.size < 21) return null
        fun k(i: Int) = Color(c[i])
        return ColorScheme(
            primary = k(0), onPrimary = k(1), primaryContainer = k(2), onPrimaryContainer = k(3),
            secondary = k(4), onSecondary = k(5), secondaryContainer = k(6), onSecondaryContainer = k(7),
            tertiary = k(8), onTertiary = k(9), tertiaryContainer = k(10), onTertiaryContainer = k(11),
            surfaceContainerLow = k(12), surfaceContainer = k(13), surfaceContainerHigh = k(14),
            onSurface = k(15), onSurfaceVariant = k(16), outline = k(17), outlineVariant = k(18),
            error = k(19), onError = k(20),
        )
    }
}

/** The phone sent its wallpaper colors. */
class ThemeService : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        events.forEach { e ->
            if (e.type != DataEvent.TYPE_CHANGED || e.dataItem.uri.path != ThemeRepo.PATH) return@forEach
            val s = DataMapItem.fromDataItem(e.dataItem).dataMap.getString("colors") ?: return@forEach
            runCatching { s.split(',').map { it.toInt() }.toIntArray() }.getOrNull()?.let { ThemeRepo.save(this, it) }
        }
    }
}
