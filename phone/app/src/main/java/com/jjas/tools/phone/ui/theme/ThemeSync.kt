package com.jjas.tools.phone.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.ui.graphics.toArgb
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable

/**
 * The phone's wallpaper colors (Material You) → the watch, so both look like one app.
 * Galaxy watches don't share their watch-face colors with apps, so the phone's palette
 * is the shared source. Sent only when it changes (a data item: no wake-ups otherwise).
 */
object ThemeSync {
    const val PATH = "/theme/colors"

    fun send(ctx: Context) {
        if (Build.VERSION.SDK_INT < 31) return
        val s = androidx.compose.material3.dynamicDarkColorScheme(ctx)
        val colors = intArrayOf(
            s.primary.toArgb(), s.onPrimary.toArgb(), s.primaryContainer.toArgb(), s.onPrimaryContainer.toArgb(),
            s.secondary.toArgb(), s.onSecondary.toArgb(), s.secondaryContainer.toArgb(), s.onSecondaryContainer.toArgb(),
            s.tertiary.toArgb(), s.onTertiary.toArgb(), s.tertiaryContainer.toArgb(), s.onTertiaryContainer.toArgb(),
            s.surfaceContainerLow.toArgb(), s.surfaceContainer.toArgb(), s.surfaceContainerHigh.toArgb(),
            s.onSurface.toArgb(), s.onSurfaceVariant.toArgb(), s.outline.toArgb(), s.outlineVariant.toArgb(),
            s.error.toArgb(), s.onError.toArgb(),
        )
        val p = ctx.getSharedPreferences("theme", Context.MODE_PRIVATE)
        val key = colors.joinToString(",")
        if (p.getString("sent", null) == key) return // same palette: nothing to send
        val req = PutDataMapRequest.create(PATH).apply { dataMap.putString("colors", key) }.asPutDataRequest()
        Wearable.getDataClient(ctx).putDataItem(req).addOnSuccessListener { p.edit().putString("sent", key).apply() }
    }
}
