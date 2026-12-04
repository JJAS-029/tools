# Auditoría de usabilidad (Wear OS · JJAS Tools)

> **Alcance («sin verificar»):** Auditoría solo sobre el código fuente ([usabilidad-wear.md](../../docs/standards/usabilidad-wear.md) y [auditor_usabilidad.md](../../docs/reviewers/auditor_usabilidad.md), sin ediciones). El renderizado real en pantalla redonda AMOLED (recortes en bordes curvos, número exacto de líneas antes de truncarse y contraste percibido bajo sol) queda **sin verificar**.

---

## Hallazgos (de mayor a menor severidad)

### 1.
- **ID:** `E1` (también `N3`)
- **Severidad:** Alta
- **Dónde:** [BatteryScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L141-L144) (`BikeScreen`), [BatteryScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L187-L191) (`WatchBatScreen`) y [BattCalc.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BattCalc.kt#L93) — Flujo de Baterías (Bici y Reloj).
- **Qué vive el usuario:** Al desplazarse por Bici o Reloj, un solo toque accidental en «Cargué 100%» o «Lo cargué» borra todos los viajes del ciclo actual y reinicia la cuenta de carga/autonomía al instante, sin confirmación ni forma de deshacer (`Deshacer` queda deshabilitado al vaciarse `trips`).
- **Evidencia:**
```kotlin
// BatteryScreens.kt L141-144
action(spec, "Cargué 100%", "Reinicia la cuenta", Icons.Rounded.BatteryChargingFull, Tone.FILLED) {
    BattRepo.updateBike { bikeCharge(it, now()) }
    longBuzz(ctx)
}
```
```kotlin
// BatteryScreens.kt L187-191
action(spec, "Lo cargué", "Marca la carga ahora", Icons.Rounded.BatteryChargingFull, Tone.FILLED) {
    reading = BattRepo.readBattery(ctx)
    BattRepo.updateWatch { watchCharge(it, reading.first, now()) }
    longBuzz(ctx)
}
```
- **Propuesta:** Pasar ambas acciones a `onLongClick` (mismo patrón que Gym y Bici Kit), cambiar el subtítulo a `"Mantén presionado"` y mostrar un Toast breve al toque simple (`"Mantén presionado para reiniciar la carga"`).

---

### 2.
- **ID:** `E1` (también `N3`)
- **Severidad:** Alta
- **Dónde:** [PlacesScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/places/PlacesScreens.kt#L205-L208) (`PlaceGoScreen`, en contraste con [PlacesScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/places/PlacesScreens.kt#L106-L121)) — Flujo de Lugares.
- **Qué vive el usuario:** Mientras camina de vuelta hacia donde dejó estacionada la bici o el auto, un toque accidental en «Actualizar aquí» sobrescribe de inmediato las coordenadas guardadas con su ubicación actual, sin confirmar ni deshacer, haciendo perder el punto original. Contradice la pantalla anterior, donde sobrescribir exige mantener presionado.
- **Evidencia:**
```kotlin
// PlacesScreens.kt L205-208
action(spec, "Actualizar aquí", "Guarda tu ubicación actual", Icons.Rounded.MyLocation,
    Tone.VARIANT, enabled = loc != null) {
    loc?.let { PlacesRepo.saveHere(idx, it); longBuzz(ctx) }
}
```
- **Propuesta:** Exigir `onLongClick` en `"Actualizar aquí"` (subtítulo `"Mantén presionado · sobrescribe"`) con un Toast `"Ubicación actualizada"` al completar y `"Mantén presionado para actualizar"` al toque simple.

---

### 3.
- **ID:** `E1` (también `N3`)
- **Severidad:** Alta
- **Dónde:** [RideScreen.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideScreen.kt#L66-L69) (`RideScreen`) — Flujo de Rodada GPS activa.
- **Qué vive el usuario:** En plena rodada en bici (con guantes, baches o la manga rozando el reloj), el botón principal «Terminar» detiene y cierra el registro GPS con un solo toque, a diferencia de «Terminar sesión» en Gym que pide mantener presionado.
- **Evidencia:**
```kotlin
// RideScreen.kt L66-69
action(spec, "Terminar", "Los km se descuentan de la bici", Icons.Rounded.Stop, Tone.FILLED) {
    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
    RideService.stop(ctx)
}
```
- **Propuesta:** Requerir `onLongClick` para detener la rodada (`longBuzz(ctx); RideService.stop(ctx)`), con subtítulo `"Mantén presionado"` y Toast explicativo en toque corto.

---

### 4.
- **ID:** `E1` (también `T3`)
- **Severidad:** Alta
- **Dónde:** [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L204-L213) y [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L233-L244) (`GymSetScreen`) — Flujo de Gym (registrar y deshacer serie).
- **Qué vive el usuario:** Si registra mal la última serie de un ejercicio (peso/reps equivocados o doble toque en «Hecha»), la pantalla salta automáticamente al siguiente ejercicio (o a «¡Terminaste!») y **«Deshacer última» desaparece** porque el nuevo ejercicio aún no tiene series; debe bajar a buscar el ejercicio anterior y reabrirlo. Además, cuando sí aparece «Deshacer última», deshacer no detiene el descanso ni vibra.
- **Evidencia:**
```kotlin
// GymScreens.kt L233-244
action(spec, "Hecha", null, Icons.Rounded.CheckCircle, Tone.FILLED) {
    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
    var n = logSet(s, if (inLb) GSet(lbToKg(lb), reps, lb) else GSet(Math.round(kg * 100) / 100.0, reps))
    // Planned sets done: on to the next PENDING exercise (skips the ones you already did).
    if (n.done[n.exIdx].size == ex.sets.size) n = nextPending(n)
    GymRepo.update(n)
    if (n.current != null) { now = System.currentTimeMillis(); GymRepo.rest(now + ex.rest * 1_000L) }
}
if (s.done[s.exIdx].isNotEmpty()) {
    val l = s.done[s.exIdx].last()
    action(spec, "Deshacer última", setText(l), Icons.Rounded.Undo) { GymRepo.update(undoSet(s)) }
}
```
- **Propuesta:** Guardar el índice del último ejercicio registrado para seguir mostrando `"Deshacer última"` tras avanzar de ejercicio o llegar a `¡Terminaste!`; al deshacer, regresar a ese ejercicio, llamar `GymRepo.rest(0)` y emitir háptica `Confirm`.

---

### 5.
- **ID:** `E4`
- **Severidad:** Alta
- **Dónde:** [RideScreen.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideScreen.kt#L44-L47) y [RideScreen.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideScreen.kt#L83-L89) (`RideScreen`) — Flujo de activar registro automático (Samsung Health).
- **Qué vive el usuario:** Al tocar «Activar automático» sin haber concedido antes permiso de ubicación, aceptar el diálogo **arranca de inmediato una rodada GPS en vivo** en lugar de pedir el permiso de ubicación en segundo plano; el usuario queda grabando una rodada por accidente y el modo automático sigue apagado.
- **Evidencia:**
```kotlin
// RideScreen.kt L44-47
val needed = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACTIVITY_RECOGNITION)
val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
    if (r.values.all { it }) RideService.start(ctx)
}
```
```kotlin
// RideScreen.kt L83-89
action(spec, "Activar automático", "Ubicación «todo el tiempo»: para medir las rutas de Samsung Health",
    Icons.Rounded.MyLocation, Tone.TONAL) {
    if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) !=
        PackageManager.PERMISSION_GRANTED
    ) ask.launch(needed)
    else askBg.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
}
```
- **Propuesta:** Usar un launcher separado para `"Activar automático"` (o un flag `pendingAction`) que, al conceder ubicación/actividad, lance `askBg.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)` en vez de `RideService.start(ctx)`.

---

### 6.
- **ID:** `E2` (también `C2`)
- **Severidad:** Alta
- **Dónde:** [DeskScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L167-L186) y [DeskScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L330-L346) (`AgentsScreen`) — Flujo de Voz (dictar pregunta, tarea o idea sin conexión con la PC).
- **Qué vive el usuario:** Los botones de dictado siguen activos aunque la PC esté sin conexión. Si dicta una idea o tarea fuera de casa y la PC no responde (`OFFLINE`), el texto dictado **se descarta por completo** tras un Toast corto (`"Sin conexión con la PC"`) y no se guarda ni se reintenta al reconectar.
- **Evidencia:**
```kotlin
// DeskScreens.kt L173-183
val sent = DeskRepo.send(voiceMode, text.toString(),
    if (voiceMode == "pregunta") null else DeskRepo.repo, follow = voiceFollow)
...
Toast.makeText(ctx, when (sent) {
    DeskRepo.Sent.OK -> if (voiceMode == "idea") "Anotando…" else "Enviado a $name"
    DeskRepo.Sent.BUSY -> "Sigue con lo anterior"
    DeskRepo.Sent.BAD_TOKEN -> "Token incorrecto"
    DeskRepo.Sent.OFFLINE -> "Sin conexión con la PC"
}, Toast.LENGTH_SHORT).show()
```
```kotlin
// DeskScreens.kt L338-341
action(spec, "Anota una idea", "En ${DeskRepo.repo}/docs/ideas.md",
    Icons.Rounded.Lightbulb, Tone.TONAL, enabled = !busy && !noToken) {
    startDictation("idea", "Tu idea", false)
}
```
- **Propuesta:** Guardar localmente el envío fallido (especialmente `"idea"`) con un botón visible `"Reintentar envío"` y reintento automático al reconectar la PC (como `GymRepo.toCopy`); o deshabilitar pregunta/tarea cuando `link != OK` indicando `"Sin PC"` para no hacer dictar en vano.

---

### 7.
- **ID:** `T1`
- **Severidad:** Media
- **Dónde:** [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L226-L229) y [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L339-L348) (`stepper`) — Flujo de Gym (ajustar peso y cambiar kg ↔ lb).
- **Qué vive el usuario:** El número de peso (`31.8 kg`, para dictar/escribir) y el texto inferior (`= 70 lb ⇄`, para cambiar de unidad) son dos `Text` clickables muy pequeños (~15 dp de alto el inferior, lejos de 48 dp) separados solo `2.dp`; con dedos sudados es fácil abrir el dictado al intentar cambiar de unidad o viceversa.
- **Evidencia:**
```kotlin
// GymScreens.kt L339-348
Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(value, style = MaterialTheme.typography.titleLarge,
        modifier = if (onValue == null) Modifier else Modifier.clickable {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm); onValue()
        })
    if (sub != null) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 2.dp).then(if (onSub == null) Modifier else Modifier.clickable {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm); onSub()
        }))
}
```
- **Propuesta:** Dejar clickable en el centro solo el peso con área ampliada (`padding(vertical = 8.dp)`) y mover el cambio `kg ↔ lb` a un botón/chip propio (≥ 48 dp) separado debajo del stepper.

---

### 8.
- **ID:** `U2`
- **Severidad:** Media
- **Dónde:** [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L281-L287) (`GymSummaryScreen`), [GymCalc.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymCalc.kt#L23), [DeskScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L322-L327) y [RideScreen.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideScreen.kt#L83) — Resumen de Gym, Voz y Rodada.
- **Qué vive el usuario:** En el resumen de Gym, todas las series con libras y `Plan:` van dentro del subtítulo de un botón (`secondaryLabel`); con 3–5 series el texto corre riesgo de truncarse justo en los pesos/reps que el usuario necesita copiar a KeepStrong (truncamiento visual exacto **sin verificar**). Ocurre igual en `AgentsScreen` (`job.answer.take(400)` en un subtítulo) y en `RideScreen` L83 (subtítulo de 66 caracteres).
- **Evidencia:**
```kotlin
// GymScreens.kt L281-287
summary(s).forEach { l ->
    action(spec, l.name, if (l.changed) "${l.sets}\nPlan: ${l.plan}" else l.sets,
        if (l.changed) Icons.Rounded.Edit else Icons.Rounded.CheckCircle,
        if (l.changed) Tone.FILLED else Tone.VARIANT) {
        Toast.makeText(ctx, if (l.changed) "Distinto al plan" else "Igual al plan", Toast.LENGTH_SHORT).show()
    }
}
```
```kotlin
// DeskScreens.kt L327
else job.answer.take(400).ifBlank { job.text.take(80) })
```
- **Propuesta:** En `GymSummaryScreen`, mostrar cada ejercicio en un bloque de texto sin límite de líneas de botón (o agrupar series iguales como `3×10 · 31.75 kg (70 lb)`), acortar el subtítulo de `RideScreen` (`"Ubicación siempre · Samsung Health"`) y resumir/separar la respuesta larga en `AgentsScreen`.

---

### 9.
- **ID:** `E4`
- **Severidad:** Media
- **Dónde:** [Widgets.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/tiles/Widgets.kt#L288-L309) (`BikeWidget` / `dayName`) vs [BattCalc.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BattCalc.kt#L178-L194) (`fmtWhen`) — Widget de Bici vs pantalla de Bici.
- **Qué vive el usuario:** Si a la bici le quedan más de 6 días de autonomía (p. ej. 10 días), la pantalla muestra `"en 10 días"`, pero el widget solo muestra el día de la semana (`"Cargar ~dom"`), induciendo a pensar que hay que cargarla este mismo fin de semana.
- **Evidencia:**
```kotlin
// Widgets.kt L300-309
private fun dayName(ts: Long, now: Long): String {
    val z = ZoneId.systemDefault()
    val d = Instant.ofEpochMilli(ts).atZone(z).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(z).toLocalDate()
    return when (d) {
        today -> "hoy"
        today.plusDays(1) -> "mañana"
        else -> listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")[d.dayOfWeek.value - 1]
    }
}
```
- **Propuesta:** Calcular `ChronoUnit.DAYS.between(today, d)` en `dayName` para devolver `"en $days días"` cuando `days >= 7`, igual que `BattCalc.kt` L192.

---

### 10.
- **ID:** `T3` (también `U1`)
- **Severidad:** Media
- **Dónde:** [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L87-L119) (`GymScreen`), [MainActivity.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L152-L158) (`MenuScreen`) y [PlacesScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/places/PlacesScreens.kt#L91-L106) (`PlacesScreen`) — Acciones al fondo de listas largas.
- **Qué vive el usuario:** Al tocar acciones ubicadas abajo, el feedback solo actualiza un texto arriba fuera de pantalla y parece que el botón no respondió: en `GymScreen`, «Actualizar rutina» no muestra `"Descargando…"` ni vibra, y elegir otro día en «Semana» no regresa el scroll arriba; en `MenuScreen`, tocar «Metro CDMX» actualiza `note` arriba; en `PlacesScreen`, tocar sin GPS solo cambia `note` arriba sin vibrar ni mostrar Toast.
- **Evidencia:**
```kotlin
// GymScreens.kt L106 y L118
action(spec, "Actualizar rutina", r?.plan, Icons.Rounded.Refresh) { scope.launch { GymRepo.load(fresh = true) } }
...
GymRepo.choose(d.day) // do this one today
```
```kotlin
// MainActivity.kt L155-156 / PlacesScreens.kt L92
if (t.route != null) open(t.route) else note = "${t.name}: pronto"
val l = loc ?: run { note = "Esperando GPS..."; return }
```
- **Propuesta:** En `GymScreen`, pasar `listState` a `ToolList` para hacer `animateScrollToItem(0)` al elegir un día y mostrar `"Descargando…"` / deshabilitar en «Actualizar rutina» con Toast final; en `MenuScreen` y `PlacesScreen`, mostrar un `Toast.LENGTH_SHORT` inmediato cuando el aviso quede fuera de vista.

---

### 11.
- **ID:** `E3`
- **Severidad:** Media
- **Dónde:** [PlacesScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/places/PlacesScreens.kt#L64-L80), [PlacesScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/places/PlacesScreens.kt#L200-L203), [DeskScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L100-L114), [GymRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymRepo.kt#L96-L97) — Permisos denegados y errores sin acción.
- **Qué vive el usuario:** Si rechaza un permiso (ubicación en Lugares, red local o actividad en Koala), solo ve un aviso estático sin botón para reintentar ni guía para Ajustes; además `AgentsScreen` dispara dos solicitudes de permiso simultáneas al abrir (L102 y L113), arriesgando que el sistema descarte la segunda. En `PlaceGoScreen`, si falla abrir Google Maps, `runCatching` guarda silencio total. Y errores como `"No respondió la PC"` o `"Token incorrecto"` no dicen qué hacer.
- **Evidencia:**
```kotlin
// DeskScreens.kt L102 y L112-114
LaunchedEffect(lanOk) { if (!lanOk) askLan.launch(LAN_PERMISSION) }
...
LaunchedEffect(Unit) {
    if (actOk) ActivityRepo.register(ctx) else askAct.launch(Manifest.permission.ACTIVITY_RECOGNITION)
}
```
```kotlin
// PlacesScreens.kt L200-203
runCatching {
    ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage("com.google.android.apps.maps")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
```
- **Propuesta:** Convertir los avisos de permiso faltante en un botón `"Dar permiso"` (con guía a Ajustes si está bloqueado), encadenar `askAct` después de `askLan` en `AgentsScreen`, mostrar Toast `"Instala Google Maps en el reloj"` en `.onFailure`, y añadir una acción clara a cada mensaje de error (`"No respondió la PC: revisa que esté prendida y en el mismo Wi-Fi"`).

---

### 12.
- **ID:** `E4` (también `U4`, `C2`)
- **Severidad:** Media
- **Dónde:** [DeskScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L256-L273), [DeskScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L322-L330) (`AgentsScreen`) y [Widgets.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/tiles/Widgets.kt#L251-L269) (`AgentsWidget`) — Estado de agentes y Voz.
- **Qué vive el usuario:** (1) Aunque el usuario elija Gemini, Voz sigue diciendo `"Pregúntale a Claude"` y el estado en curso dice `"Claude trabaja…"`, generando contradicciones como `"Tarea · Gemini · repo: Claude trabaja…"`. (2) Sin conexión y con datos viejos (`!fresh`), si el último snapshot tenía `d.needs != null` o `claudeSince > 0`, `AgentsScreen` lo muestra en presente y **oculta** `"Último dato hace X"`; igual en el widget grande donde `"Semana X% libre"` oculta la antigüedad.
- **Evidencia:**
```kotlin
// DeskScreens.kt L322-325 y L330
if (job != null) info(spec,
    "${modeLabel(job.mode)}${if (job.agent.isNotEmpty()) " · ${agentLabel(job.agent)}" else ""}" +
        "${if (job.mode != "pregunta") " · ${job.repo}" else ""}: " +
        if (job.busy) "Claude trabaja…" else if (job.state == "error") "no se pudo" else "listo",
...
action(spec, "Pregúntale a Claude", if (noToken) "Falta el token" else "Dicta o escribe",
```
```kotlin
// DeskScreens.kt L266-272
when {
    d == null -> ""
    d.needs != null -> d.needs.ifBlank { "Revisa la PC" }
    d.claude && claudeSince > 0 && now - claudeSince > 60_000 -> "Va ${fmtSpan(now - claudeSince)}"
    d.agy && agySince > 0 && now - agySince > 60_000 -> "Va ${fmtSpan(now - agySince)}"
    !fresh -> "Último dato hace ${fmtSpan(now - d.ts)}"
    else -> "Al momento"
})
```
- **Propuesta:** Cambiar `"Claude trabaja…"` a `"trabajando…"` y `"Pregúntale a Claude"` a `"Hacer pregunta"` (o reflejar `agentLabel(DeskRepo.agent)`). Evaluar `!fresh` primero en `AgentsScreen` (y `now - d.ts > 10 * 60_000L` en el widget grande) para mostrar siempre `"Sin conexión · hace X"` cuando el dato es viejo.

---

### 13.
- **ID:** `T3`
- **Severidad:** Media
- **Dónde:** [DeskScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L170-L215), [DeskScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L347-L374) (`AgentsScreen`) — Flujo de Voz, permisos y ajustes de PC.
- **Qué vive el usuario:** Tras dictar, el envío por Wi-Fi tarda varios segundos sin mostrar `"Enviando…"` ni deshabilitar los botones, invitando a dictar dos veces. Tampoco se muestra estado en curso al pulsar «Permitir»/«Denegar» (L199–205), ni hay háptica/confirmación al cambiar agente, repo, PC, dirección IP o token.
- **Evidencia:**
```kotlin
// DeskScreens.kt L199-205 y L347-350
val answer: (String, Boolean) -> Unit = { id, allow ->
    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
    scope.launch {
        val r = DeskRepo.answer(id, allow)
        Toast.makeText(ctx, answerText(r, allow), Toast.LENGTH_SHORT).show()
    }
}
...
action(spec, "Agente: ${agentLabel(DeskRepo.agent)}", ..., Tone.VARIANT) { DeskRepo.nextAgent() }
```
- **Propuesta:** Agregar estados `sendingVoice` y `answering` para mostrar `"Enviando…"` y deshabilitar mientras corre la petición; añadir háptica `Confirm` a los selectores y Toast corto al guardar token o dirección IP.

---

### 14.
- **ID:** `E2` (también `U4`)
- **Severidad:** Media
- **Dónde:** [MainActivity.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L49-L52), [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L270-L274) (`GymSummaryScreen`) y [BatteryScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L76) / [BatteryScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L155) — Reanudación tras cerrar proceso o apagar pantalla.
- **Qué vive el usuario:** (1) `GymRepo.init(this)` no se llama en `MainActivity.onCreate`: si el sistema recrea la app en el resumen de Gym, el primer frame ve `toCopy` vacío (parpadea `"Ya copiado"`) y `LaunchedEffect(idx)` no reintenta subir la sesión a la PC al cargarse porque `idx` no cambió. (2) En `BatteriesScreen` y `WatchBatScreen`, la batería del reloj se lee una sola vez en `remember`, así que al apagar/encender pantalla cargando o volver atrás muestra un porcentaje desactualizado.
- **Evidencia:**
```kotlin
// GymScreens.kt L270-274
LaunchedEffect(Unit) { GymRepo.init(ctx) }
val entry = GymRepo.toCopy.getOrNull(idx)
var sending by remember { mutableStateOf(false) }
LaunchedEffect(idx) { if (entry != null && !entry.second) { sending = true; GymRepo.send(idx); sending = false } }
```
```kotlin
// BatteryScreens.kt L76 y L155
val (lvl, _) = remember { BattRepo.readBattery(ctx) }
...
var reading by remember { mutableStateOf(BattRepo.readBattery(ctx)) }
```
- **Propuesta:** Llamar `GymRepo.init(this)` y `KitRepo.init(this)` en `MainActivity.onCreate` (y usar `LaunchedEffect(idx, entry?.first?.start)` en `GymSummaryScreen`). En `BatteriesScreen` y `WatchBatScreen`, refrescar `BattRepo.readBattery(ctx)` dentro de `WhileVisible`.

---

### 15.
- **ID:** `U2` (también `C3`, `U1`)
- **Severidad:** Baja
- **Dónde:** [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L181), [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L289), [DeskScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L338-L383) y [Widgets.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/tiles/Widgets.kt#L221-L227) (`KoalaWidget`) — Jerga técnica, accesibilidad de barras y fin de descanso.
- **Qué vive el usuario:** Aparecen rutas o nombres técnicos (`"gym/stats"`, `"${DeskRepo.repo}/docs/ideas.md"`, `"Abre monitor_cel en la PC"`). En `KoalaWidget`, las tres barras (Comida, Ánimo, Energía) dependen solo de posición y color, sin iniciales ni etiquetas. Y en `GymSetScreen` (L181), el scroll vuelve arriba al iniciar el descanso pero no al terminar si el usuario bajó a revisar ejercicios.
- **Evidencia:**
```kotlin
// GymScreens.kt L289 y DeskScreens.kt L383
action(spec, if (sending) "Guardando…" else "Guardar en la PC", "gym/stats", Icons.Rounded.Upload, ...
...
DeskRepo.server.removePrefix("http://").ifBlank { "Abre monitor_cel en la PC" })
```
```kotlin
// Widgets.kt L221-227
RemoteRow(horizontalArrangement = RemoteArrangement.spacedBy(4.rdp)) {
    Bar(m.food, Color(com.jjas.tools.wear.desk.needArgb(m.food)))
    Bar(m.mood, Color(com.jjas.tools.wear.desk.needArgb(m.mood)))
    Bar(m.energy, Color(com.jjas.tools.wear.desk.needArgb(m.energy)))
}
```
- **Propuesta:** Cambiar a lenguaje natural (`"Guarda tu historial"`, `"En tus ideas del proyecto"`, `"Abre el panel en la PC"`), añadir iniciales (`C`, `A`, `E`) a las barras del widget grande de Koala, y en `GymSetScreen` L181 hacer `list.animateScrollToItem(0)` también cuando `resting` pase a `false`.

---

## Bien hecho

1. **Confirmación consistente en Gym y Bici Kit:** `"Terminar sesión"`, `"Descartar sesión"`, `"Copiado ✓"` ([GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L249-L261), [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L299-L302)) y el mantenimiento en [BikeKitScreen.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BikeKitScreen.kt#L43-L50) ya exigen mantener presionado con Toast informativo (`E1`).
2. **Navegación atrás limpia al terminar Gym:** [MainActivity.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L130-L133) limpia `"gymset"` de la pila con `popUpTo("gymset") { inclusive = true }`, evitando volver a una sesión cerrada (`N1`).
3. **Lo urgente salta arriba y cuida el contexto:** Permisos de Claude ([DeskScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L225-L239)) y el contador de descanso en Gym ([GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L181-L202)) suben automáticamente al primer lugar; el descanso mantiene la pantalla encendida solo mientras corre y vibra al acabar (`U1`, `N2`, `C1`).
4. **Modo sin PC sólido en Gym:** [GymRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymRepo.kt#L66-L78) y [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L71-L75) conservan la semana completa, repiten el ciclo tras 7 días avisándolo claramente y reenvían sesiones pendientes al reconectar (`C2`, `E2`).
5. **Entrada pensada para reloj con corona y sin teclado:** [EditKmScreen](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L198-L240) enfoca el `Picker` para la corona giratoria y [GymSetScreen](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L226-L232) usa steppers `−/+` con `kgStep` inteligente y `contentDescription` en botones de ícono (`T2`, `T4`, `C3`).

---

## Veredicto

La app tiene una base muy bien pensada para la muñeca (offline en Gym, permisos/descansos arriba y corona en selectores), pero antes de confiarle entrenamientos y rodadas reales urge proteger con mantener-presionado las acciones de un toque que borran datos (`Cargué 100%`, `Terminar` rodada, `Actualizar aquí`), corregir el arranque accidental de rodada en `Activar automático` y asegurar que deshacer series en Gym y dictar sin red nunca hagan perder trabajo.
