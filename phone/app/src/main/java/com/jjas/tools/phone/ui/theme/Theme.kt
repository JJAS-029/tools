package com.jjas.tools.phone.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/** Always dark, with the watch's green palette, so they match. */
private val ExpressiveDark = darkColorScheme(
    primary = Green90,
    onPrimary = Green10,
    primaryContainer = Green30,
    onPrimaryContainer = Green90,
    secondary = Blue90,
    onSecondary = Blue10,
    secondaryContainer = Blue30,
    onSecondaryContainer = Blue90,
    tertiary = Violet90,
    onTertiary = Violet10,
    tertiaryContainer = Violet30,
    onTertiaryContainer = Violet90,
    error = Coral90,
    onError = Coral10,
    background = Surface0,
    onBackground = OnSurface,
    surface = Surface0,
    onSurface = OnSurface,
    onSurfaceVariant = OnSurfaceVar,
    surfaceContainerLowest = Surface0,
    surfaceContainerLow = Surface1,
    surfaceContainer = Surface2,
    surfaceContainerHigh = Surface3,
    surfaceContainerHighest = Surface3,
    outline = Outline,
    outlineVariant = Outline,
)

/** Expressive: generous corners. */
private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(32.dp),
    extraLarge = RoundedCornerShape(40.dp),
)

/** Light or dark: «auto» follows the phone; «light» / «dark» is your choice (Ajustes → Tema). */
object ThemePref {
    var mode by androidx.compose.runtime.mutableStateOf("auto")
        private set
    fun load(ctx: android.content.Context) { mode = ctx.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE).getString("theme", "auto") ?: "auto" }
    fun set(ctx: android.content.Context, m: String) {
        ctx.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE).edit().putString("theme", m).apply(); mode = m
    }
}

/**
 * Colors from your wallpaper (Material You, Android 12+), like the rest of the phone and the
 * watch; the green palette only as a fallback. Dark or light as [ThemePref] says.
 */
@Composable
fun JJASToolsTheme(content: @Composable () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) { ThemePref.load(ctx) }
    val dark = when (ThemePref.mode) { "light" -> false; "dark" -> true; else -> androidx.compose.foundation.isSystemInDarkTheme() }
    com.jjas.tools.phone.brief.P.dark = dark
    // Status and navigation bar icons dark on light, light on dark
    val view = androidx.compose.ui.platform.LocalView.current
    if (!view.isInEditMode) androidx.compose.runtime.SideEffect {
        (view.context as? android.app.Activity)?.window?.let { w ->
            androidx.core.view.WindowCompat.getInsetsController(w, view).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
        }
    }
    val scheme = when {
        android.os.Build.VERSION.SDK_INT >= 31 -> if (dark) androidx.compose.material3.dynamicDarkColorScheme(ctx) else androidx.compose.material3.dynamicLightColorScheme(ctx)
        dark -> ExpressiveDark
        else -> androidx.compose.material3.lightColorScheme()
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = Typography,
        shapes = ExpressiveShapes,
        content = content,
    )
}
