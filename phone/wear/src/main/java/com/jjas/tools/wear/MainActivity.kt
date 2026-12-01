package com.jjas.tools.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Train
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { WearApp() }
    }
}

private data class Tool(val name: String, val icon: ImageVector)

private val TOOLS = listOf(
    Tool("Baterías", Icons.Rounded.BatteryChargingFull),
    Tool("Lugares", Icons.Rounded.Place),
    Tool("Koala", Icons.Rounded.Pets),
    Tool("Metro CDMX", Icons.Rounded.Train),
    Tool("Pomodoro", Icons.Rounded.Timer),
)

@Composable
fun WearApp() {
    MaterialTheme {
        AppScaffold {
            val listState = rememberTransformingLazyColumnState()
            val spec = rememberTransformationSpec()
            val haptics = LocalHapticFeedback.current
            var last by remember { mutableStateOf("¡Hola, Ultra 2!") }

            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(state = listState, contentPadding = contentPadding) {
                    item {
                        ListHeader(
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        ) { Text("JJAS Tools") }
                    }
                    item {
                        Text(
                            last,
                            modifier = Modifier.transformedHeight(this, spec),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(TOOLS.size) { i ->
                        val t = TOOLS[i]
                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                last = "${t.name}: pronto"
                            },
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                            icon = { Icon(t.icon, contentDescription = null) },
                            label = { Text(t.name) },
                        )
                    }
                }
            }
        }
    }
}
