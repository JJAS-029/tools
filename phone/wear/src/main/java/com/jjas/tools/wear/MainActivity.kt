package com.jjas.tools.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.jjas.tools.wear.battery.BatteriesScreen
import com.jjas.tools.wear.battery.BattRepo
import com.jjas.tools.wear.battery.BikeScreen
import com.jjas.tools.wear.battery.EditKmScreen
import com.jjas.tools.wear.battery.WatchBatScreen
import com.jjas.tools.wear.koala.ActivityRepo
import com.jjas.tools.wear.koala.KoalaScreen
import com.jjas.tools.wear.places.PlaceGoScreen
import com.jjas.tools.wear.places.PlacesRepo
import com.jjas.tools.wear.places.PlacesScreen
import com.jjas.tools.wear.ui.ToolList
import com.jjas.tools.wear.ui.action
import com.jjas.tools.wear.ui.header
import com.jjas.tools.wear.ui.info

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BattRepo.init(this)
        ActivityRepo.init(this)
        PlacesRepo.init(this)
        setContent { WearApp() }
    }
}

private data class Tool(val name: String, val icon: ImageVector, val route: String?)

private val TOOLS = listOf(
    Tool("Baterías", Icons.Rounded.BatteryChargingFull, "battery"),
    Tool("Lugares", Icons.Rounded.Place, "places"),
    Tool("Koala", Icons.Rounded.Pets, "koala"),
    Tool("Metro CDMX", Icons.Rounded.Train, null),
    Tool("Pomodoro", Icons.Rounded.Timer, null),
)

@Composable
fun WearApp() {
    MaterialTheme {
        AppScaffold {
            val nav = rememberSwipeDismissableNavController()
            SwipeDismissableNavHost(navController = nav, startDestination = "menu") {
                composable("menu") { MenuScreen { nav.navigate(it) } }
                composable("battery") {
                    BatteriesScreen(onBike = { nav.navigate("bike") }, onWatch = { nav.navigate("watchbat") })
                }
                composable("bike") {
                    BikeScreen(onEdit = { BattRepo.editIdx = it; nav.navigate("editkm") })
                }
                composable("watchbat") { WatchBatScreen() }
                composable("koala") { KoalaScreen() }
                composable("places") { PlacesScreen(onGo = { nav.navigate("placego/$it") }) }
                composable("placego/{idx}") { e ->
                    PlaceGoScreen(e.arguments?.getString("idx")?.toIntOrNull() ?: 0)
                }
                composable("editkm") { EditKmScreen(onDone = { nav.popBackStack() }) }
            }
        }
    }
}

@Composable
private fun MenuScreen(open: (String) -> Unit) {
    val haptics = LocalHapticFeedback.current
    var note by remember { mutableStateOf("Tus herramientas") }
    ToolList { spec ->
        header(spec, "JJAS Tools")
        info(spec, note, "")
        TOOLS.forEach { t ->
            action(spec, t.name, icon = t.icon) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                if (t.route != null) open(t.route) else note = "${t.name}: pronto"
            }
        }
    }
}
