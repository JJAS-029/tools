package com.jjas.tools.wear

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Train
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.jjas.tools.wear.desk.AgentsScreen
import com.jjas.tools.wear.desk.DeskRepo
import com.jjas.tools.wear.desk.DeskService
import com.jjas.tools.wear.koala.ActivityRepo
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
        DeskRepo.init(this)
        com.jjas.tools.wear.battery.KitRepo.init(this)
        // Older versions counted steps with an alarm: remove it (the Koala no longer counts steps).
        com.jjas.tools.wear.koala.cancelOldStepAlarm(this)
        handle(intent)
        // The alerts service survives reboots and app updates only if restarted here.
        if (DeskRepo.alerts) DeskService.start(this)
        setContent { WearApp(startRoute) { startRoute = null } }
    }

    // A state: a new route from a notification/widget navigates without rebuilding the UI.
    private var startRoute by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** Extras: "route" (open a screen) and "server" (PC address, also via adb). */
    private fun handle(i: Intent?) {
        // "server" and "token" from outside (adb) only in debug builds: in release another app on the
        // watch could point us to its own server and collect the token (security audit 2026-12-02, S10).
        val debuggable = (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (debuggable) {
            i?.getStringExtra("server")?.let { DeskRepo.saveServer(it) }
            i?.getStringExtra("token")?.let { DeskRepo.saveToken(it) } // adb: --es token xxxxxxxx
        }
        startRoute = i?.getStringExtra("route")
    }
}

private data class Tool(val name: String, val icon: ImageVector, val route: String?)

// Ordered by daily use (design audit #8). Bici Kit also lives inside Baterías › Bici.
private val TOOLS = listOf(
    Tool("Koala y agentes", Icons.Rounded.Pets, "koala"),
    Tool("Baterías", Icons.Rounded.BatteryChargingFull, "battery"),
    Tool("Metro CDMX", Icons.Rounded.Train, "metro"),
    Tool("QR", Icons.Rounded.QrCode2, "qr"),
    Tool("Lugares", Icons.Rounded.Place, "places"),
    Tool("Bici Kit", Icons.Rounded.Build, "bikekit"),
)

@Composable
fun WearApp(startRoute: String? = null, onRouteShown: () -> Unit = {}) {
    // Colors from the watch face (dynamic color, like the phone's wallpaper); default palette if the watch has none.
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // Galaxy watches don't share them: then the phone's wallpaper colors (ThemeRepo).
    LaunchedEffect(Unit) { com.jjas.tools.wear.ui.ThemeRepo.init(ctx) }
    val scheme = androidx.wear.compose.material3.dynamicColorScheme(ctx) ?: com.jjas.tools.wear.ui.ThemeRepo.scheme
    MaterialTheme(colorScheme = scheme ?: androidx.wear.compose.material3.ColorScheme()) {
        AppScaffold {
            val nav = rememberSwipeDismissableNavController()
            LaunchedEffect(startRoute) {
                if (startRoute != null) { nav.navigate(startRoute) { launchSingleTop = true }; onRouteShown() }
            }
            SwipeDismissableNavHost(navController = nav, startDestination = "menu") {
                composable("menu") { MenuScreen { nav.navigate(it) } }
                composable("battery") {
                    BatteriesScreen(onBike = { nav.navigate("bike") }, onWatch = { nav.navigate("watchbat") })
                }
                composable("bike") {
                    BikeScreen(
                        onEdit = { BattRepo.editIdx = it; nav.navigate("editkm") },
                        onRide = { nav.navigate("ride") },
                        onKit = { nav.navigate("bikekit") },
                    )
                }
                composable("watchbat") { WatchBatScreen() }
                composable("bikekit") { com.jjas.tools.wear.battery.BikeKitScreen() }
                composable("ride") { com.jjas.tools.wear.battery.RideScreen() }
                // Koala and agents are one screen now (widgets and notifications use both routes).
                composable("koala") { AgentsScreen(onPcSettings = { nav.navigate("agentspc") }) }
                composable("agents") { AgentsScreen(onPcSettings = { nav.navigate("agentspc") }) }
                composable("agentspc") { AgentsScreen(pcOnly = true) }
                composable("places") { PlacesScreen(onGo = { nav.navigate("placego/$it") }) }
                composable("placego/{idx}") { e ->
                    PlaceGoScreen(e.arguments?.getString("idx")?.toIntOrNull() ?: 0)
                }
                composable("metro") {
                    com.jjas.tools.wear.metro.MetroScreen(
                        onPick = { nav.navigate("metropick/$it") }, onRoute = { nav.navigate("metroroute") },
                        onTrip = { nav.navigate("metrotrip") { launchSingleTop = true } }, onCard = { nav.navigate("metrocard") },
                    )
                }
                composable("metropick/{slot}") { e ->
                    val slot = e.arguments?.getString("slot") ?: "from"
                    com.jjas.tools.wear.metro.MetroPickLineScreen(slot) { nav.navigate("metroline/$slot/$it") }
                }
                composable("metroline/{slot}/{line}") { e ->
                    com.jjas.tools.wear.metro.MetroPickStationScreen(e.arguments?.getString("slot") ?: "from",
                        e.arguments?.getString("line") ?: "1") { nav.popBackStack("metro", inclusive = false) }
                }
                composable("metroroute") {
                    com.jjas.tools.wear.metro.MetroRouteScreen(onStart = {
                        nav.navigate("metrotrip") { popUpTo("metro") { inclusive = false } }
                    })
                }
                composable("metrotrip") {
                    com.jjas.tools.wear.metro.MetroTripScreen(onDone = {
                        // Opened from the «bajas en la siguiente» notification: Metro may not be behind it.
                        if (!nav.popBackStack("metro", inclusive = false)) nav.navigate("metro") { popUpTo("metrotrip") { inclusive = true } }
                    })
                }
                composable("metrocard") { com.jjas.tools.wear.metro.MetroCardScreen() }
                composable("qr") {
                    com.jjas.tools.wear.qr.QrListScreen(onShow = { nav.navigate("qrshow/$it") }, onAdd = { nav.navigate("qradd") },
                        onEdit = { nav.navigate("qredit/$it") })
                }
                composable("qredit/{idx}") { e ->
                    com.jjas.tools.wear.qr.QrEditScreen(e.arguments?.getString("idx")?.toIntOrNull() ?: 0) { nav.popBackStack() }
                }
                composable("qradd") { com.jjas.tools.wear.qr.QrAddScreen(onDone = { nav.popBackStack() }) }
                composable("qrshow/{idx}") { e ->
                    com.jjas.tools.wear.qr.QrShowScreen(e.arguments?.getString("idx")?.toIntOrNull() ?: 0)
                }
                composable("editkm") { EditKmScreen(onDone = { nav.popBackStack() }) }
            }
        }
    }
}

@Composable
private fun MenuScreen(open: (String) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    ToolList { spec ->
        header(spec, "JJAS Tools")
        TOOLS.forEach { t ->
            action(spec, t.name, icon = t.icon) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                t.route?.let(open)
            }
        }
    }
}
