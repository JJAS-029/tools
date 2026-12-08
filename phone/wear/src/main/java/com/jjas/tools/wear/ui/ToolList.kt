package com.jjas.tools.wear.ui

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight

/** Scrollable screen with the M3 Expressive list effect (items shrink at the edges). */
@Composable
fun ToolList(
    state: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
    topPadding: androidx.compose.ui.unit.Dp? = null, // smaller than the default to start higher
    content: TransformingLazyColumnScope.(TransformationSpec) -> Unit,
) {
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { pad ->
        val dir = androidx.compose.ui.platform.LocalLayoutDirection.current
        val padding = if (topPadding == null) pad else androidx.compose.foundation.layout.PaddingValues(
            start = pad.calculateStartPadding(dir), end = pad.calculateEndPadding(dir),
            top = topPadding, bottom = pad.calculateBottomPadding(),
        )
        TransformingLazyColumn(state = state, contentPadding = padding) { content(spec) }
    }
}

enum class Tone { FILLED, TONAL, VARIANT }

fun TransformingLazyColumnScope.header(spec: TransformationSpec, text: String) = item {
    ListHeader(
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
        transformation = SurfaceTransformation(spec),
    ) { Text(text) }
}

/** Big value on top, small label below (Pixel Watch style), no background. */
fun TransformingLazyColumnScope.info(spec: TransformationSpec, title: String, sub: String) = item {
    Column(
        // Plain text: no shrink effect (it would overlap the neighbours while scrolling).
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (sub.isNotEmpty()) Text(
            sub,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** A tip or explanation at the foot of a screen: small and quiet (not the weight of a key value). */
fun TransformingLazyColumnScope.note(text: String) = item {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

fun TransformingLazyColumnScope.action(
    spec: TransformationSpec,
    label: String,
    sub: String? = null,
    icon: ImageVector? = null,
    tone: Tone = Tone.TONAL,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) = item {
    val colors = when (tone) {
        Tone.FILLED -> ButtonDefaults.buttonColors()
        Tone.TONAL -> ButtonDefaults.filledTonalButtonColors()
        Tone.VARIANT -> ButtonDefaults.filledVariantButtonColors()
    }
    Button(
        onClick = onClick,
        onLongClick = onLongClick,
        enabled = enabled,
        colors = colors,
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
        transformation = SurfaceTransformation(spec),
        icon = icon?.let { { Icon(it, contentDescription = null) } },
        secondaryLabel = sub?.let { { Text(it) } },
        label = { Text(label) },
    )
}

/** The app's page in the system settings (a permission you said no to, to turn it on there). */
fun openAppSettings(ctx: Context) {
    runCatching {
        ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            android.net.Uri.fromParts("package", ctx.packageName, null)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Strong vibration (alerts: low battery, charge recorded). */
fun longBuzz(ctx: Context) {
    runCatching {
        ctx.getSystemService(Vibrator::class.java)
            .vibrate(VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE))
    }
}
