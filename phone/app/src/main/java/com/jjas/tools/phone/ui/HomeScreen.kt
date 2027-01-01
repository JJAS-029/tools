package com.jjas.tools.phone.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.ElectricBike
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import com.jjas.tools.phone.rides.RideSync
import com.jjas.tools.phone.rides.rideLine
import kotlinx.coroutines.launch

/** Al Día: four sections in a bar at the bottom (Hoy, Dinero, Movilidad, Ajustes). */
@Composable
fun HomeScreen() {
    val ctx = LocalContext.current
    // Once when the app opens (not each time the card scrolls back into view).
    LaunchedEffect(Unit) { RideSync.refreshAccess(ctx); if (RideSync.ui.value.hasAccess) RideSync.sync(ctx, urgent = true) }
    var tab by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    val p = com.jjas.tools.phone.brief.P
    // «Revisar» from the night notification: go to Dinero (it opens the review)
    val review by com.jjas.tools.phone.money.MoneyNav.review.collectAsState()
    LaunchedEffect(review) { if (review) tab = 1 }
    // Each tab keeps its scroll and choices when you come back
    val saved = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    Box(Modifier.fillMaxSize().background(p.bg)) {
        saved.SaveableStateProvider(tab) { when (tab) {
            0 -> com.jjas.tools.phone.brief.TodayScreen(inTab = true)
            1 -> com.jjas.tools.phone.money.MoneyScreen()
            2 -> Section("Movilidad") { item { BikeCard() }; item { RidesCard() }; item { MiCardCard() }; item { PlacesCard() } }
            else -> Section("Ajustes") {
                item { ThemeCard() }; item { BriefCard() }; item { WatchKeyCard() }; item { VoiceCard() }; item { BankCard() }
                item { com.jjas.tools.phone.money.ImportCard {} }
            }
        } }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(p.bar).navigationBarsPadding().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround) {
            listOf(Icons.Rounded.WbSunny to "Hoy", Icons.Rounded.AccountBalanceWallet to "Dinero",
                Icons.Rounded.DirectionsBike to "Movilidad", Icons.Rounded.Settings to "Ajustes").forEachIndexed { i, (ic, name) ->
                Column(Modifier.clip(RoundedCornerShape(16.dp))
                    .selectable(selected = tab == i, role = androidx.compose.ui.semantics.Role.Tab) { tab = i }.padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    // Material icons like the rest of the app; the active one sits in the pill (Material 3 navigation bar)
                    Box(Modifier.size(56.dp, 30.dp).clip(RoundedCornerShape(16.dp)).background(if (tab == i) p.chipStrong else Color.Transparent),
                        contentAlignment = Alignment.Center) { Icon(ic, contentDescription = null, tint = if (tab == i) p.text else p.dim, modifier = Modifier.size(22.dp)) }
                    Text(name, fontSize = 12.sp, color = if (tab == i) p.text else p.dim,
                        fontWeight = if (tab == i) androidx.compose.ui.text.font.FontWeight.Bold else null)
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text(title, style = MaterialTheme.typography.displaySmall, color = com.jjas.tools.phone.brief.P.text) }
        content()
    }
}

@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
        ShapeTile(M3Shapes.Sunny, MaterialTheme.colorScheme.tertiary, Icons.Rounded.Watch,
            MaterialTheme.colorScheme.onTertiary, size = 56.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Al Día", style = MaterialTheme.typography.displaySmall)
            Text("Compañera del Bip Max", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ShapeTile(shape: Shape, bg: Color, icon: ImageVector, fg: Color, size: Dp = 52.dp) {
    Box(Modifier.size(size).clip(shape).background(bg), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(size * 0.5f))
    }
}

/** Bike rides: Samsung Health → Health Connect → the watch's bike battery. */
@Composable
private fun RidesCard() {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val st by RideSync.ui.collectAsState()
    val scope = rememberCoroutineScope()
    val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        scope.launch { RideSync.refreshAccess(ctx); if (RideSync.ui.value.hasAccess) RideSync.sync(ctx, urgent = true) }
    }

    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = cs.secondaryContainer) {
        Column(Modifier.padding(20.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShapeTile(M3Shapes.Cookie9, cs.secondary, Icons.Rounded.DirectionsBike, cs.onSecondary)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Rodadas de bici", style = MaterialTheme.typography.titleLarge, color = cs.onSecondaryContainer)
                    Text("Los km reales de Samsung Health se descuentan de la batería de la bici en el reloj.",
                        style = MaterialTheme.typography.bodySmall, color = cs.onSecondaryContainer)
                }
            }
            if (st.status.isNotEmpty()) Text(st.status, style = MaterialTheme.typography.bodyMedium, color = cs.onSecondaryContainer)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!st.hasAccess && RideSync.available(ctx)) {
                    Button(onClick = {
                        ask.launch(if (RideSync.backgroundSupported(ctx)) RideSync.permissions + RideSync.BACKGROUND else RideSync.permissions)
                    }) { Text("Dar permiso") }
                }
                if (st.hasAccess) FilledTonalButton(onClick = { scope.launch { RideSync.sync(ctx, urgent = true) } }) { Text("Sincronizar ahora") }
            }
            st.rides.take(8).forEach {
                Text(rideLine(it), style = MaterialTheme.typography.bodyMedium, color = cs.onSecondaryContainer)
            }
        }
    }
}

/** Tarjeta MI: bring the card to the back of the phone with the app open; the balance goes to the watch. */
@Composable
private fun MiCardCard() {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val r by com.jjas.tools.phone.metro.MiCardProbe.result.collectAsState()
    val bal by com.jjas.tools.phone.metro.MiCardProbe.balance.collectAsState()
    LaunchedEffect(Unit) { com.jjas.tools.phone.metro.MiCardProbe.load(ctx) }
    // NFC off or missing: say it, with the way to turn it on (it used to just do nothing).
    val nfc = android.nfc.NfcAdapter.getDefaultAdapter(ctx)
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = cs.tertiaryContainer) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShapeTile(M3Shapes.Clover, cs.tertiary, Icons.Rounded.CreditCard, cs.onTertiary)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Tarjeta MI", style = MaterialTheme.typography.titleLarge, color = cs.onTertiaryContainer)
                    Text("El saldo real de tu tarjeta, para el Metro en el reloj.", style = MaterialTheme.typography.bodySmall,
                        color = cs.onTertiaryContainer)
                }
            }
            bal?.let { (cents, ts) ->
                Text("$%.2f".format(cents / 100.0), style = MaterialTheme.typography.displaySmall, color = cs.onTertiaryContainer)
                val trips = cents / 500
                Text("$trips ${if (trips == 1) "viaje" else "viajes"} de Metro · leída " +
                    android.text.format.DateUtils.getRelativeTimeSpanString(ts).toString().lowercase(),
                    style = MaterialTheme.typography.bodyMedium, color = cs.onTertiaryContainer)
            }
            if (nfc == null) Text("Este teléfono no tiene NFC: escribe el saldo en el reloj.", style = MaterialTheme.typography.bodyMedium, color = cs.error)
            else if (!nfc.isEnabled) {
                Text("El NFC está apagado: préndelo para leer la tarjeta.", style = MaterialTheme.typography.bodyMedium, color = cs.error)
                FilledTonalButton(onClick = { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_NFC_SETTINGS)) }) { Text("Prender NFC") }
            }
            Text(r.ifEmpty { "Acerca la tarjeta a la parte de atrás del teléfono con esta pantalla abierta: el saldo se manda al reloj." },
                style = MaterialTheme.typography.bodySmall, color = cs.onTertiaryContainer)
        }
    }
}

/** WhatsApp voice notes in the headphones (gym): switch, the two permissions, and a test. */
/** Light, dark or like the phone. */
@Composable
private fun ThemeCard() {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val mode = com.jjas.tools.phone.ui.theme.ThemePref.mode
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = cs.surfaceContainerHigh) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Tema", style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("auto" to "Como el cel", "light" to "Claro", "dark" to "Oscuro").forEach { (k, s) ->
                    androidx.compose.material3.FilterChip(selected = mode == k, onClick = { com.jjas.tools.phone.ui.theme.ThemePref.set(ctx, k) }, label = { Text(s) })
                }
            }
        }
    }
}

/** Link the watch: after this, only the watch gets answers from this app (not other apps on the phone). */
@Composable
private fun WatchKeyCard() {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val s = com.jjas.tools.phone.metro.BalanceServer
    var linked by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(s.linked(ctx)) }
    var waiting by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(s.pairing()) }
    // While waiting, look every second whether the watch took the key
    LaunchedEffect(waiting) {
        while (waiting) { kotlinx.coroutines.delay(1000); linked = s.linked(ctx); if (!s.pairing()) waiting = false }
    }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = cs.surfaceContainerHigh) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Reloj", style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
            Text(when {
                waiting -> "Abre la app en el reloj ahora (2 minutos). Se vincula solo."
                linked -> "Vinculado ✓ Solo tu reloj puede pedirle datos a Al Día (pila, rodadas, saldo, notas)."
                else -> "Sin vincular: cualquier app del cel podría pedirle datos a Al Día. Vincúlalo una vez."
            }, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!waiting) androidx.compose.material3.Button(onClick = { if (linked) s.unlink(ctx); s.startPairing(ctx); linked = false; waiting = true }) {
                    Text(if (linked) "Vincular otra vez" else "Vincular reloj")
                }
            }
        }
    }
}

@Composable
private fun VoiceCard() {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val v = com.jjas.tools.phone.voice.VoiceNotes
    val st by v.ui.collectAsState()
    // Re-checked each time the app comes back (after granting a permission in Settings)
    var tick by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val files = androidx.compose.runtime.remember(tick) { v.filesAccess() }
    val listener = androidx.compose.runtime.remember(tick) { v.listenerAccess(ctx) }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = cs.primaryContainer) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShapeTile(M3Shapes.Sunny, cs.primary, Icons.Rounded.Headphones, cs.onPrimary)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Notas de voz", style = MaterialTheme.typography.titleLarge, color = cs.onPrimaryContainer)
                    Text("Las de WhatsApp suenan solas si traes audífonos. Sin audífonos no suenan.",
                        style = MaterialTheme.typography.bodySmall, color = cs.onPrimaryContainer)
                }
                androidx.compose.material3.Switch(checked = st.enabled, onCheckedChange = { v.setEnabled(ctx, it) })
            }
            if (!listener) FilledTonalButton(onClick = {
                ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }) { Text("Permitir ver avisos de WhatsApp") }
            if (!files) FilledTonalButton(onClick = {
                ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    android.net.Uri.parse("package:" + ctx.packageName)))
            }) { Text("Permitir leer los audios") }
            if (st.status.isNotEmpty()) Text(st.status, style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = {
                    val r = v.replay()
                    if (r != "ok") android.widget.Toast.makeText(ctx, if (r == "sin_audifonos") "Conecta tus audífonos: sin ellos no suena" else "Aún no hay nota guardada", android.widget.Toast.LENGTH_SHORT).show()
                }) { Text("Repetir última") }
                FilledTonalButton(onClick = { v.stop() }) { Text("Detener") }
            }
        }
    }
}

/** Places saved on the watch (bike, keys…): when and a map with all of them. */
@Composable
private fun BankCard() {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val b = com.jjas.tools.phone.voice.BankNotes
    var on by androidx.compose.runtime.remember { b.load(ctx); androidx.compose.runtime.mutableStateOf(b.enabled) }
    var keep by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(b.collect) }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = cs.secondaryContainer) { Column {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Movimientos del banco", style = MaterialTheme.typography.titleLarge, color = cs.onSecondaryContainer)
                Text("Compras, pagos y depósitos en tus audífonos. Promociones y códigos no se leen.",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSecondaryContainer)
            }
            androidx.compose.material3.Switch(checked = on, onCheckedChange = { b.setEnabled(ctx, it); on = it })
        }
        Row(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Guardar cada movimiento (comercio y monto, sin números de tarjeta) solo en este cel, para revisarlo en la noche en Dinero. Lo que no revises en 2 semanas se borra.",
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = cs.onSecondaryContainer)
            androidx.compose.material3.Switch(checked = keep, onCheckedChange = { b.setCollect(ctx, it); keep = it })
        }
    } }
}

/** The e-bike battery as the watch counts it; here you can say you charged it or fix the numbers. */
@Composable
private fun BikeCard() {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val w = com.jjas.tools.phone.watch.WatchState
    LaunchedEffect(Unit) { w.refreshBike(ctx) }
    val b by w.bike.collectAsState()
    var askCharge by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var adjust by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = cs.tertiaryContainer) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShapeTile(M3Shapes.Sunny, cs.tertiary, Icons.Rounded.ElectricBike, cs.onTertiary)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Pila de la bici", style = MaterialTheme.typography.titleLarge, color = cs.onTertiaryContainer)
                    Text(b?.let { "Le quedan ~${it.leftKm} km de ${it.rangeKm}" } ?: "Aún sin datos: abre Bici en el reloj.",
                        style = MaterialTheme.typography.bodyMedium, color = cs.onTertiaryContainer)
                }
                b?.let { Text("${it.pct} %", style = MaterialTheme.typography.headlineMedium, color = cs.onTertiaryContainer) }
            }
            b?.let {
                androidx.compose.material3.LinearProgressIndicator(progress = { it.pct / 100f }, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    color = if (it.pct <= com.jjas.tools.phone.watch.WatchState.WARN_PCT) cs.error else cs.tertiary, trackColor = cs.surface)
                val since = if (it.chargeTs > 0) "Cargada " + android.text.format.DateUtils.getRelativeTimeSpanString(it.chargeTs).toString().lowercase() else "Sin carga registrada"
                Text(since + if (it.pending) " · el cambio pasa al reloj cuando abras Bici allá" else "",
                    style = MaterialTheme.typography.bodySmall, color = cs.onTertiaryContainer)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { askCharge = true }) { Text("La cargué") }
                FilledTonalButton(onClick = { adjust = true }) { Text("Ajustar") }
            }
        }
    }
    if (askCharge) androidx.compose.material3.AlertDialog(onDismissRequest = { askCharge = false },
        title = { Text("¿La cargaste al 100 %?") }, text = { Text("Empieza una pila nueva desde ahora; las rodadas de antes ya no se descuentan.") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { w.editBike(ctx, true, null, null); askCharge = false }) { Text("Sí, cargada") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { askCharge = false }) { Text("Cancelar") } })
    if (adjust) {
        var range by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf((b?.rangeKm ?: 50).toString()) }
        var left by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(b?.leftKm?.toString() ?: "") }
        val r = range.toIntOrNull()?.takeIf { it in 5..300 }
        val l = left.replace(',', '.').toDoubleOrNull()
        val okLeft = left.isBlank() || (l != null && r != null && l in 0.0..r.toDouble())
        androidx.compose.material3.AlertDialog(onDismissRequest = { adjust = false }, title = { Text("Ajustar la pila") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    androidx.compose.material3.OutlinedTextField(range, { range = it.filter(Char::isDigit).take(3) }, singleLine = true,
                        label = { Text("Autonomía con la pila llena (km)") }, isError = r == null,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
                    androidx.compose.material3.OutlinedTextField(left, { left = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(5) }, singleLine = true,
                        label = { Text("Km que le quedan ahora (opcional)") }, isError = !okLeft,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(enabled = r != null && okLeft, onClick = {
                w.editBike(ctx, false, r, if (left.isBlank()) null else l); adjust = false }) { Text("Guardar") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { adjust = false }) { Text("Cancelar") } })
    }
}

@Composable
private fun PlacesCard() {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val w = com.jjas.tools.phone.watch.WatchState
    val list by w.places.collectAsState()
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = cs.surfaceContainerHigh) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShapeTile(M3Shapes.Clover, cs.primary, Icons.Rounded.Place, cs.onPrimary)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Lugares", style = MaterialTheme.typography.titleLarge)
                    Text("Lo que guardas en el reloj (la bici, las llaves…), en un mapa.", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (list.isEmpty()) Text("Aún no llega ninguno del reloj. Guarda uno allá (Lugares, o Bici → «Dejé la bici aquí») con el cel cerca y Zepp abierto, y aparece aquí.", style = MaterialTheme.typography.bodyMedium)
            list.forEach {
                Text("${it.name} · " + android.text.format.DateUtils.getRelativeTimeSpanString(it.ts).toString().lowercase(),
                    style = MaterialTheme.typography.bodyMedium)
            }
            if (list.isNotEmpty()) Button(onClick = {
                ctx.startActivity(android.content.Intent(ctx, com.jjas.tools.phone.watch.MapActivity::class.java))
            }) { Text("Ver en el mapa") }
        }
    }
}

/** Morning and night summary (our «Now Brief»): switch, times, voice, permissions and a try-now. */
@Composable
private fun BriefCard() {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val b = com.jjas.tools.phone.brief.Brief
    val st by b.ui.collectAsState()
    val scope = rememberCoroutineScope()
    var tick by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var health by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
    LaunchedEffect(tick) {
        health = !RideSync.available(ctx) ||
            RideSync.client(ctx).permissionController.getGrantedPermissions().containsAll(b.healthPermissions)
    }
    val askHealth = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { tick++ }
    val askLoc = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { tick++ }
    val loc = androidx.compose.runtime.remember(tick) {
        ctx.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }
    val cal = androidx.compose.runtime.remember(tick) {
        ctx.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }
    fun hhmm(m: Int) = "%d:%02d".format(m / 60, m % 60)
    fun pick(cur: Int, set: (Int) -> Unit) = android.app.TimePickerDialog(ctx, { _, h, m -> set(h * 60 + m) }, cur / 60, cur % 60, true).show()

    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = cs.primaryContainer) {
        Column(Modifier.padding(20.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShapeTile(M3Shapes.Sunny, cs.primary, Icons.Rounded.WbSunny, cs.onPrimary)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Resumen del día", style = MaterialTheme.typography.titleLarge, color = cs.onPrimaryContainer)
                    Text("En la mañana: clima, agenda, sueño, pilas y Tarjeta MI. En la noche: pasos, bici, lo gastado y qué cargar. Llega también al reloj.",
                        style = MaterialTheme.typography.bodySmall, color = cs.onPrimaryContainer)
                }
                androidx.compose.material3.Switch(checked = st.enabled, onCheckedChange = { b.set(ctx, enabled = it) })
            }
            if (st.enabled) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { pick(st.morning) { b.set(ctx, morning = it) } }) { Text("Mañana " + hhmm(st.morning)) }
                    FilledTonalButton(onClick = { pick(st.night) { b.set(ctx, night = it) } }) { Text("Noche " + hhmm(st.night)) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Leerlo en audífonos (si no los traes, al ponértelos)", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer)
                    androidx.compose.material3.Switch(checked = st.speak, onCheckedChange = { b.set(ctx, speak = it) })
                }
                if (!loc) FilledTonalButton(onClick = { askLoc.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION) }) {
                    Text("Permitir ubicación aproximada (clima)")
                }
                if (!cal) FilledTonalButton(onClick = { askLoc.launch(android.Manifest.permission.READ_CALENDAR) }) {
                    Text("Permitir ver la agenda")
                }
                if (!health) FilledTonalButton(onClick = { askHealth.launch(b.healthPermissions) }) { Text("Permitir sueño y pasos") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        ctx.startActivity(android.content.Intent(ctx, com.jjas.tools.phone.brief.TodayActivity::class.java))
                    }) { Text("Abrir Hoy") }
                    FilledTonalButton(onClick = {
                        scope.launch { b.run(ctx, night = java.time.LocalTime.now().hour >= 15) }
                    }) { Text("Mandar resumen") }
                }
                if (st.last.isNotEmpty()) Text(st.last, style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer)
            }
        }
    }
}
