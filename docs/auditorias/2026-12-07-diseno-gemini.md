> Estado (2026-12-07): #5 y el fondo blanco del QR ya estaban resueltos por la auditoría de usabilidad. Arreglados #2–#4 y #6–#15 (Ajustes de PC aparte, tonos y textos de «mantener», colores de línea por luminancia, barras con número, menú por uso diario, íconos únicos, español sin jerga ni emojis, widget con datos viejos marcados, tarjeta MI con su cabecera, note() para consejos). Pendiente #1 (paleta del reloj): decisión del usuario.

# Auditoría de diseño UX · JJAS Tools (reloj y teléfono)

Auditoria realizada contra [diseno-wear.md](../../docs/standards/diseno-wear.md) por un auditor Goldfish en contexto limpio (`auditor_diseno.md`), revisando las 19 rutas de reloj y teléfono como una sola app. Sin ediciones aplicadas.

---

## Hallazgos (15)

### 1. Paleta de colores rota entre teléfono y reloj
- **ID:** `T1`
- **Severidad:** Alta
- **Dónde:** [MainActivity.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L96) frente a [Theme.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/theme/Theme.kt#L10-L25) y [Color.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/theme/Color.kt#L5-L15) (toda la app del reloj vs. app compañera del teléfono).
- **Qué se ve:** La app del teléfono construye una paleta verde/azul/violeta declarando que iguala a la del reloj, pero el reloj invoca `MaterialTheme` sin `colorScheme` y hereda los colores por defecto de Wear Material 3, rompiendo la identidad visual compartida. *(Apariencia real de la paleta por defecto en el Galaxy Watch Ultra 2: sin verificar).*
- **Evidencia:**
  ```kotlin
  // Color.kt:5-6 y Theme.kt:10-12
  // Green palette, the same as the watch (M3 Expressive style).
  val Green90 = Color(0xFF9DF5B0)
  /** Always dark, with the watch's green palette, so they match. */
  private val ExpressiveDark = darkColorScheme(primary = Green90, ...)

  // wear/MainActivity.kt:96
  fun WearApp(startRoute: String? = null, onRouteShown: () -> Unit = {}) {
      MaterialTheme {
  ```
- **Propuesta:** Definir un `ColorScheme` de Wear Material 3 con los mismos tokens (`Green90`, `Green10`, `Green30`, `Blue90`, `Violet90`, `Coral90`) y pasarlo a `MaterialTheme(colorScheme = ...)` en `WearApp`.

### 2. «Koala y agentes» concentra demasiadas herramientas en una sola lista
- **ID:** `J3`
- **Severidad:** Alta
- **Dónde:** [DeskScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L245-L440) (`AgentsScreen`) comparado con [BatteryScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L79-L88), [RideScreen.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideScreen.kt#L55-L84) y [PlacesScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/places/PlacesScreens.kt#L102-L137).
- **Qué se ve:** Una sola lista reúne 6 secciones y ~25–33 elementos: permisos, Koala + arcoíris + barras, resumen del día, cuotas repetidas, avisos, 3 comandos de voz + respuesta de hasta 400 caracteres centrados, selectores de agente/repo y configuración técnica de PC/IP/token. Lo diario («Avisarme», «Voz») queda enterrado y las respuestas largas forman bloques densos difíciles de leer en pantalla redonda. *(Corte exacto del primer pantallazo en el reloj: sin verificar).*
- **Evidencia:**
  ```kotlin
  // DeskScreens.kt:248, 296, 316, 326, 342, 349, 399
  header(spec, "Claude pide permiso")
  header(spec, "Tu día lo alimenta")
  header(spec, "Cuotas")
  header(spec, "En el reloj")
  header(spec, "Voz")
  else job.answer.take(400).ifBlank { job.text.take(80) })
  header(spec, "PC")
  ```
- **Propuesta:** Mover la sección técnica «PC» (buscar PC, IP, token, cambiar PC) —y opcionalmente «Tu día lo alimenta»— a una subpantalla «Ajustes de PC» accesible desde un único botón `Tone.VARIANT` al final de `AgentsScreen`, y acortar la vista previa de `job.answer` en lista (~140–160 caracteres).

### 3. Tonos `FILLED` invertidos en «Bici Kit» e inconsistentes en acciones destructivas
- **ID:** `D1`
- **Severidad:** Alta
- **Dónde:** [BikeKitScreen.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BikeKitScreen.kt#L55-L60), [BatteryScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L119-L191) y [RideScreen.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideScreen.kt#L66) frente a [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L244-L245), [PlacesScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/places/PlacesScreens.kt#L213-L214) y [QrScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt#L186).
- **Qué se ve:** En «Antes de salir» de `Bici Kit`, los elementos **ya marcados** brillan como `Tone.FILLED` (acción principal) mientras lo pendiente queda apagado en `Tone.VARIANT`. Además, las acciones destructivas o de reinicio por mantener presionado usan `Tone.FILLED` en Baterías/Rodada (`Cargué 100%`, `Lo cargué`, `Terminar`), pero `Tone.VARIANT` en Metro (`Terminar viaje`), Lugares (`Actualizar aquí`) y QR (`Borrar`).
- **Evidencia:**
  ```kotlin
  // BikeKitScreen.kt:57-59
  action(spec, name, if (ok) "Listo" else "Toca para marcar",
      if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
      if (ok) Tone.FILLED else Tone.VARIANT)

  // BatteryScreens.kt:143 vs QrScreens.kt:186 y MetroScreens.kt:244-245
  action(spec, "Cargué 100%", "Mantén presionado · reinicia la cuenta", Icons.Rounded.BatteryChargingFull, Tone.FILLED, ...)
  action(spec, "Borrar", "Mantén presionado", Icons.Rounded.Delete, Tone.VARIANT, ...)
  action(spec, if (next == null) "Terminar" else "Terminar viaje", ..., if (next == null) Tone.FILLED else Tone.VARIANT, ...)
  ```
- **Propuesta:** En el checklist de `BikeKitScreen`, invertir el énfasis (`Tone.TONAL` para pendiente, `Tone.VARIANT` para «Listo») y estandarizar todas las acciones destructivas o de reinicio por mantener presionado a `Tone.VARIANT` en toda la app.

### 4. Textos que dicen «Toca» en botones que exigen mantener presionado
- **ID:** `D1`
- **Severidad:** Alta
- **Dónde:** [BatteryScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L109) vs. [L143-L147](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L143-L147) (`BikeScreen`), y [L182](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L182) vs. [L191-L196](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L191-L196) (`WatchBatScreen`).
- **Qué se ve:** Cuando no hay carga registrada, ambas pantallas indican `"Toca Cargué 100%"` y `"Toca Lo cargué"`, contradiciendo el comportamiento real del botón (tocar solo muestra un toast pidiendo mantener presionado).
- **Evidencia:**
  ```kotlin
  // BatteryScreens.kt:109 y 143, 147
  info(spec, "Sin carga", "Toca Cargué 100%")
  action(spec, "Cargué 100%", "Mantén presionado · reinicia la cuenta", ...,
      onLongClick = { ... }) { android.widget.Toast.makeText(ctx, "Mantén presionado para reiniciar la carga", ...).show() }

  // BatteryScreens.kt:182 y 191, 196
  info(spec, "Sin carga", "Toca Lo cargué")
  action(spec, "Lo cargué", "Mantén presionado · marca la carga", ...,
      onLongClick = { ... }) { android.widget.Toast.makeText(ctx, "Mantén presionado para marcar la carga", ...).show() }
  ```
- **Propuesta:** Cambiar los subtítulos de las líneas 109 y 182 a `"Mantén «Cargué 100%»"` y `"Mantén «Lo cargué»"`.

### 5. Tramos informativos del Metro renderizados como botones interactivos vacíos
- **ID:** `D1`
- **Severidad:** Alta
- **Dónde:** [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L67-L80) y [L179-L180](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L179-L180) (`MetroRouteScreen`) frente a [L127](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L127) (`MetroPickLineScreen`).
- **Qué se ve:** `MetroRouteScreen` reutiliza `lineButton` —un `Button` con `onClick = {}` vacío— para listar los tramos del viaje, haciéndolos idénticos a los botones seleccionables de `MetroPickLineScreen` aunque tocarlos no hace nada.
- **Evidencia:**
  ```kotlin
  // MetroScreens.kt:67-71 y 179-180
  private fun TransformingLazyColumnScope.lineButton(...) = item {
      Button(onClick = onClick, ...)
  }
  lineButton(spec, line(leg.line)!!, "${line(leg.line)!!.name} dir. ${leg.toward}",
      "${leg.stops} est. · hasta ${leg.to}") {}
  ```
- **Propuesta:** Crear un bloque visual no interactivo (`Card` o `Surface` con `SurfaceTransformation`, sin `onClick`) para los tramos en `MetroRouteScreen`, manteniendo `lineButton` solo en `MetroPickLineScreen`.

### 6. Contraste forzado a negro en todas las líneas del Metro (y color de línea sobre negro al elegir estación)
- **ID:** `D3`
- **Severidad:** Alta
- **Dónde:** [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L72-L73) (`lineButton`) y [L144](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L144), [L152-L153](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L152-L153) (`MetroPickStationScreen`).
- **Qué se ve:** `lineButton` fuerza texto e ícono en `Color.Black` (y subtítulo al 75% de opacidad) sobre el color de las 12 líneas del Metro, comprometiendo la legibilidad en líneas oscuras (azul L2, café L9, morada LA, verde L8). A la inversa, `MetroPickStationScreen` dibuja el color de línea directo como texto sobre fondo negro. *(Valores hex exactos de cada línea y contraste real en pantalla AMOLED: sin verificar).*
- **Evidencia:**
  ```kotlin
  // MetroScreens.kt:72-73
  colors = ButtonDefaults.buttonColors(containerColor = Color(ln.color), contentColor = Color.Black,
      secondaryContentColor = Color.Black.copy(alpha = 0.75f), iconColor = Color.Black),

  // MetroScreens.kt:144 y 152-153
  Text(ln.name, style = MaterialTheme.typography.titleMedium, color = Color(ln.color))
  Text(ln.stations[i], ..., color = if (sel) Color(ln.color) else MaterialTheme.colorScheme.onSurfaceVariant)
  ```
- **Propuesta:** Elegir `Color.White` o `Color.Black` según la luminancia de `Color(ln.color)` en `lineButton`, y en `MetroPickStationScreen` usar texto claro sobre negro acompañado de un punto/píldora con el color oficial de la línea.

### 7. Barras del Koala dependen solo del color (y en el widget no tienen etiquetas)
- **ID:** `D3`
- **Severidad:** Media
- **Dónde:** [KoalaHome.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/KoalaHome.kt#L112-L139) (`NeedsBars` en `AgentsScreen`) y [Widgets.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/tiles/Widgets.kt#L221-L227) (`KoalaWidget`).
- **Qué se ve:** En la pantalla principal, las barras de Comida, Ánimo y Energía omiten su valor numérico o símbolo de alerta, apoyándose solo en el color y la longitud. En `KoalaWidget`, las tres barras aparecen seguidas sin texto, número ni ícono, imposibilitando saber qué barra representa cada necesidad de un vistazo.
- **Evidencia:**
  ```kotlin
  // KoalaHome.kt:125-137
  private fun NeedBar(label: String, value: Int, color: Color, modifier: Modifier) {
      Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
          Text(label, style = MaterialTheme.typography.labelSmall, ...)
          Box(Modifier.fillMaxWidth().height(8.dp)...background(color.copy(alpha = 0.25f))) { ... }
      }
  }
  // Widgets.kt:221-226
  RemoteRow(horizontalArrangement = RemoteArrangement.spacedBy(4.rdp)) {
      Bar(m.food, Color(com.jjas.tools.wear.desk.needArgb(m.food)))
      Bar(m.mood, Color(com.jjas.tools.wear.desk.needArgb(m.mood)))
      Bar(m.energy, Color(com.jjas.tools.wear.desk.needArgb(m.energy)))
  }
  ```
- **Propuesta:** Mostrar el porcentaje junto a la etiqueta en `NeedBar` (`"$label $value%"`) y colocar una inicial compacta (`C`, `Á`, `E`) o el dato corto sobre cada barra en `KoalaWidget`.

### 8. Menú principal con entrada duplicada («Bici Kit»), profundidad innecesaria para «Bici/Rodada» y resto de «pronto»
- **ID:** `A1`
- **Severidad:** Media
- **Dónde:** [MainActivity.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L83-L92) y [L166-L178](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L166-L178) (`MenuScreen`) comparado con [BatteryScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L72-L89) y [L117-L120](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L117-L120).
- **Qué se ve:** «Bici Kit» existe a la vez en el menú principal y dentro de `BikeScreen`, mientras que «Bici» y «Empezar rodada» (uso diario) exigen 2–3 toques pasando por la pantalla intermedia `BatteriesScreen` (solo 2 filas). Además, `MenuScreen` conserva un `info(spec, "Tus herramientas", "")` y lógica muerta de `"pronto"` que desperdicia espacio arriba del menú.
- **Evidencia:**
  ```kotlin
  // wear/MainActivity.kt:85-92 y 166-176
  private val TOOLS = listOf(
      Tool("Baterías", Icons.Rounded.BatteryChargingFull, "battery"),
      Tool("Lugares", Icons.Rounded.Place, "places"),
      Tool("Koala y agentes", Icons.Rounded.Pets, "koala"),
      Tool("Bici Kit", Icons.Rounded.Build, "bikekit"),
      Tool("QR", Icons.Rounded.QrCode2, "qr"),
      Tool("Metro CDMX", Icons.Rounded.Train, "metro"),
  )
  var note by remember { mutableStateOf("Tus herramientas") }
  ...
  info(spec, note, "")
  if (t.route != null) open(t.route) else { note = "${t.name}: pronto" ... }
  ```
- **Propuesta:** Quitar `info(spec, note, "")` y el fallback `"pronto"` de `MenuScreen`; dejar `Bici Kit` únicamente dentro de `Bici` (o al final si se quiere acceso directo) y ordenar el menú por frecuencia diaria (`Koala y agentes`, `Baterías`, `Metro CDMX`, `QR`, `Lugares`).

### 9. Íconos reutilizados con significados distintos en la misma app
- **ID:** `D4`
- **Severidad:** Media
- **Dónde:** [MainActivity.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L89) / [BatteryScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L120) / [BikeKitScreen.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BikeKitScreen.kt#L40) vs. [DeskScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L370) (`Build`); [PlacesScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/places/PlacesScreens.kt#L55) vs. [DeskScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L299-L313) (`Favorite`); [BatteryScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L53) (`Work`); [QrScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt#L86-L87) (`Contacts`).
- **Qué se ve:** `Icons.Rounded.Build` significa tanto «mantenimiento de bici / Bici Kit» como «Encárgale una tarea de código» en Agentes; `Icons.Rounded.Favorite` se usa para «lugar Koala», «permiso de actividad/sueño» y «Mimar»; en `BikeScreen` dos viajes distintos repiten `Work`, y en `QR` WhatsApp y Contacto usan el mismo `Contacts`.
- **Evidencia:**
  ```kotlin
  // BikeKitScreen.kt:40 vs DeskScreens.kt:369-370
  if (s.due) Icons.Rounded.Warning else Icons.Rounded.Build
  action(spec, "Encárgale una tarea", ..., Icons.Rounded.Build, Tone.TONAL, ...)

  // PlacesScreens.kt:55 vs DeskScreens.kt:298-299, 313
  "koala" to Icons.Rounded.Favorite
  action(spec, "Dar permiso de actividad", ..., Icons.Rounded.Favorite, Tone.FILLED)
  action(spec, "Mimar", ..., Icons.Rounded.Favorite, Tone.TONAL)

  // BatteryScreens.kt:53 y QrScreens.kt:86-87
  private val USE_ICONS = listOf(Icons.Rounded.Work, Icons.Rounded.Work, Icons.Rounded.Home, Icons.Rounded.ShoppingBag)
  QrType.WHATSAPP to Icons.Rounded.Contacts, ..., QrType.CONTACT to Icons.Rounded.Contacts
  ```
- **Propuesta:** Asignar un ícono distinto por idea: `Icons.Rounded.Assignment` (o `Terminal`) para tareas de agentes, `Icons.Rounded.Bedtime` para permiso de sueño/actividad, `Icons.Rounded.Chat` para WhatsApp en QR e íconos diferenciados para las dos primeras rutas de `USE_ICONS`.

### 10. Mezcla de inglés, jerga técnica, emojis aislados y vocabulario desigual
- **ID:** `D2`
- **Severidad:** Media
- **Dónde:** [BatteryScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L143-L197), [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L116-L182), [PlacesScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/places/PlacesScreens.kt#L222), [QrScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt#L103), [DeskScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L278-L428) y [HomeScreen.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L105-L136).
- **Qué se ve:** Cinco pantallas muestran el título en inglés `"Tip"`; `AgentsScreen` introduce jerga (`"Repo"`, `"commits"`, `"IP de la PC"`, `"tokens"`) y emojis (`✋`, `✅`, `❌`) que no existen en el resto de la app; se mezcla `"Baterías"` con `"pila"` (`WatchBatScreen`, `HomeScreen`), `"Cargué 100%"` vs. `"Lo cargué"`, `"transbordo(s)"` y `"1 viajes de Metro"`.
- **Evidencia:**
  ```kotlin
  // BatteryScreens.kt:151, 185 y HomeScreen.kt:105
  info(spec, "Tip", "Mantén un viaje para editar sus km")
  if (s.etaTs > 0) "Se acaba la pila" else ...
  Text("Los km reales de Samsung Health se descuentan de la pila de la bici en el reloj.", ...)

  // DeskScreens.kt:278, 312, 389, 396 y MetroScreens.kt:182
  d.needs != null -> "✋ Claude te necesita"
  info(spec, "Koala de la PC: comida ${d.food}%", "Tus commits lo alimentan")
  action(spec, "Repo: ${DeskRepo.repo}", ...)
  info(spec, "${if (n.ok) "✅" else "❌"} ${n.title}", ...)
  "${r.stops} estaciones" + if (r.transfers > 0) " · ${r.transfers} transbordo(s)" else ""
  ```
- **Propuesta:** Sustituir `"Tip"` por `"Consejo"`, `"Repo"` por `"Proyecto"`, `"pila"` por `"batería"`, retirar emojis sueltos en `AgentsScreen`, y pluralizar correctamente `"viaje/viajes"` y `"transbordo/transbordos"`.

### 11. Riesgo de recorte en pantalla redonda y solape con la hora en pantallas especiales
- **ID:** `R1` (y `R3`)
- **Severidad:** Media
- **Dónde:** [KoalaHome.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/KoalaHome.kt#L53-L83), [BatteryScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L220-L248) (`EditKmScreen`), [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L142-L163) (`MetroPickStationScreen`), [L215-L223](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L215-L223) (`MetroTripScreen`) y [QrScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt#L225-L247) (`QrShowScreen`).
- **Qué se ve:** `KoalaRainbow` usa ancho fijo `210.dp` con `topPadding = 26.dp` (en la zona estrecha superior del círculo) y desplaza la imagen `4.dp` hacia abajo; `EditKmScreen` y `MetroPickStationScreen` carecen de padding seguro frente a la hora superior (`TimeText`) y el borde inferior (y `"Elegir ${estación}"` no tiene `TextOverflow.Ellipsis`); en `MetroTripScreen`, `r.to` puede invadir el anillo de `92.dp`; y `QrShowScreen` no desactiva `TimeText` del `AppScaffold` sobre el fondo blanco. *(Todo recorte o solape visual exacto en el Galaxy Watch Ultra 2: sin verificar).*
- **Evidencia:**
  ```kotlin
  // KoalaHome.kt:58, 83
  Canvas(Modifier.size(width = 210.dp, height = 112.dp)) { ... }
  modifier = Modifier.size(86.dp).offset(y = 4.dp)

  // MetroScreens.kt:142-144, 161 y 217-221
  ScreenScaffold { Column(Modifier.fillMaxSize(), ...) { ... label = { Text("Elegir ${ln.stations[state.selectedOptionIndex]}", maxLines = 1) } } }
  WavyRing(..., modifier = Modifier.size(92.dp))
  Text(r.to, style = MaterialTheme.typography.labelSmall, ..., maxLines = 1)

  // QrScreens.kt:225-226
  Box(Modifier.fillMaxSize().background(Color.White)...)
  ```
- **Propuesta:** Añadir `padding(horizontal = 18.dp, vertical = 28.dp)` en `EditKmScreen` y `MetroPickStationScreen` y usar botón `"Listo"` en ambos; hacer `KoalaRainbow` proporcional al ancho disponible sin `offset` desbordado; acotar el texto dentro de `WavyRing` con `widthIn` + `Ellipsis`; y envolver `QrShowScreen` en `ScreenScaffold(timeText = {})`.

### 12. `AgentsWidget` muestra estados caducados que la pantalla sí protege
- **ID:** `A3`
- **Severidad:** Media
- **Dónde:** [Widgets.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/tiles/Widgets.kt#L251-L267) (`AgentsWidget`) frente a [DeskScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L236-L288) (`AgentsScreen`).
- **Qué se ve:** `AgentsScreen` evita mostrar un `"Claude te necesita"` o `"trabajando"` antiguo cuando pasan >30 s sin conexión, pero `AgentsWidget` muestra esos títulos sin comprobar frescura; además, en `LargeCard`, la cuota semanal sustituye al subtítulo `"Hace …"`, ocultando que el dato está desactualizado.
- **Evidencia:**
  ```kotlin
  // Widgets.kt:251-256 y 266-267
  val title = when {
      d == null -> "Sin datos de la PC"
      d.needs != null -> "Claude te necesita"
      d.who != null -> "${d.who} trabaja"
      else -> "Nadie trabaja"
  }
  if (big) LargeCard(context, "agents", { Ring(pct, color, value, 72) }, title,
      d?.claudeWeek?.let { "Semana ${it.freePct}% libre" } ?: sub)
  ```
- **Propuesta:** Cuando `now - d.ts > 10 * 60_000L`, cambiar el título de `AgentsWidget` a `"Sin conexión"` y mantener `"Hace …"` como subtítulo también en `LargeCard`.

### 13. Tarjetas desiguales en la app compañera del teléfono
- **ID:** `T1`
- **Severidad:** Media
- **Dónde:** [HomeScreen.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L98-L108) (`RidesCard`) frente a [L127-L141](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L127-L141) (`MiCardCard`) y [ExpressiveShapes.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/ExpressiveShapes.kt#L42-L60).
- **Qué se ve:** La cabecera y `RidesCard` usan una ficha gráfica expresiva (`ShapeTile` + ícono), mientras `MiCardCard` presenta el título sin ícono ni `ShapeTile`, rompiendo el lenguaje visual de la pantalla. Además, `M3Shapes.Clover` y `M3Shapes.Cookie12` quedan sin uso.
- **Evidencia:**
  ```kotlin
  // HomeScreen.kt:100-104 (RidesCard) vs 132-133 (MiCardCard)
  Row(verticalAlignment = Alignment.CenterVertically) {
      ShapeTile(M3Shapes.Cookie9, cs.secondary, Icons.Rounded.DirectionsBike, cs.onSecondary)
      ...
      Text("Rodadas de bici", style = MaterialTheme.typography.titleLarge, ...)
  }
  Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("Tarjeta MI", style = MaterialTheme.typography.titleLarge, color = cs.onTertiaryContainer)
  ```
- **Propuesta:** Agregar `ShapeTile(M3Shapes.Clover, cs.tertiary, Icons.Rounded.CreditCard, cs.onTertiary)` en `MiCardCard` con la misma cabecera en `Row` que `RidesCard`.

### 14. Tipografía hero y estilo de anillos inconsistentes entre pantallas
- **ID:** `J2`
- **Severidad:** Baja
- **Dónde:** [RideScreen.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideScreen.kt#L58-L59), [BatteryScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L52-L65), [PlacesScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/places/PlacesScreens.kt#L190-L199), [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L215-L221) y [HomeScreen.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L135).
- **Qué se ve:** El dato principal usa 4 tamaños distintos según la pantalla (`displayLarge` en Rodada, `displayMedium` en Baterías, `displaySmall` en Lugares, `titleMedium` en Viaje Metro y Tarjeta MI), `"faltan $left"` arranca en minúscula en `MetroTripScreen`, y la pista del `WavyRing` usa un morado fijo (`0xFF2F2A35`) en Baterías pero `surfaceContainer` en Metro.
- **Evidencia:**
  ```kotlin
  // RideScreen.kt:58 | BatteryScreens.kt:52,63 | PlacesScreens.kt:190 | MetroScreens.kt:217,219
  Text(..., style = MaterialTheme.typography.displayLarge)
  private val TRACK = Color(0xFF2F2A35)
  Text(big, style = MaterialTheme.typography.displayMedium)
  Text(..., style = MaterialTheme.typography.displaySmall, color = dial)
  WavyRing(..., track = MaterialTheme.colorScheme.surfaceContainer, ...)
  Text(if (next == null) "Llegaste" else "faltan $left", style = MaterialTheme.typography.titleMedium)
  ```
- **Propuesta:** Unificar la cifra hero a `displayMedium` (y `displaySmall` cuando es texto largo como `"¡Llegaste!"` o saldo en `MetroCardScreen`), capitalizar `"Faltan $left"` y usar `MaterialTheme.colorScheme.surfaceContainer` como `track` por defecto en `WavyRing`.

### 15. `info()` mezcla datos clave con notas al pie y deja huecos vacíos cuando `sub` está vacío
- **ID:** `J3`
- **Severidad:** Baja
- **Dónde:** [ToolList.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/ui/ToolList.kt#L61-L75), llamado con `sub = ""` en [MainActivity.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L169), [DeskScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L285), [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L175), [QrScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt#L179), y para `"Tip"` en [BatteryScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L151).
- **Qué se ve:** `info()` siempre dibuja un segundo `Text(sub)` aunque sea `""` (generando espacio en blanco muerto) y da el mismo peso tipográfico (`titleMedium`) a consejos secundarios (`"Tip"`, `"Cómo funciona"`) que a los datos clave (`"24 km/h"`, `"$25.00"`).
- **Evidencia:**
  ```kotlin
  // ToolList.kt:67-73
  Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
  Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, ...)
  ```
- **Propuesta:** En `ToolList.kt`, omitir el segundo `Text` si `sub.isEmpty()` y añadir un helper `note(spec, text)` en `bodySmall` + `onSurfaceVariant` para consejos y explicaciones al pie.

---

## Bien hecho

1. **Columna vertebral compartida en el reloj ([ToolList.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/ui/ToolList.kt#L35-L103)):** Casi todas las pantallas se construyen sobre `ToolList` (`TransformingLazyColumn` con `SurfaceTransformation`), `header`, `info` y `action`, lo que da consistencia al scroll y las formas.
2. **Protección AMOLED y lectura en `QrShowScreen` ([QrScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt#L208-L239)):** El fondo blanco y brillo máximo solo se activan aquí, se apagan automáticamente tras 60 s restaurando el brillo anterior y el tamaño del QR (`0.54f * screenWidthDp`) está pensado para caber dentro del círculo.
3. **Prioridad inmediata a permisos urgentes ([DeskScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L240-L256)):** Cuando Claude pide permiso, `AgentsScreen` desplaza automáticamente la lista al índice 0 y presenta «Permitir» (`Tone.FILLED`) y «Denegar» (`Tone.VARIANT`) por encima del resto.
4. **Uso natural de la corona en selectores ([MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L138-L149), [BatteryScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BatteryScreens.kt#L216-L233)):** Kilómetros y estaciones solicitan foco para la corona en `Picker`, y las líneas de Metro desactivan la repetición circular (`shouldRepeatOptions = false`) para respetar las terminales reales.
5. **App del teléfono enfocada y sin sobrecarga ([HomeScreen.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L49-L142)):** Solo muestra las dos utilidades reales que requieren el teléfono (sincronización de rodadas con Health Connect y lectura NFC de Tarjeta MI), con explicaciones breves y sin menús sobrantes.

---

## Sistema de diseño propuesto

- **Componentes y tonos (`ToolList.kt`):**
  - `Tone.FILLED`: máximo **1** acción principal por pantalla (p. ej. «Empezar rodada», «Empezar viaje», «Permitir», «Agregar QR»). Nunca para ítems ya completados ni para reinicios destructivos.
  - `Tone.TONAL`: acciones habituales y elementos pendientes.
  - `Tone.VARIANT`: acciones secundarias, configuración, ítems ya completados y **todas** las acciones destructivas o de reinicio.
  - `info(title, sub)`: solo datos o estados (sin dibujar `sub` si está vacío). Nuevo `note(text)` en `bodySmall` para consejos y pies.
  - Bloques informativos de color (tramos de Metro): tarjeta no interactiva, nunca `Button` con `onClick = {}`.
- **Gestos:**
  - Toque simple = acción segura o abrir detalle.
  - Mantener presionado + `longBuzz` + toast guía al tocar = toda acción destructiva, reinicio o borrado (`Cargué 100%`, `Lo cargué`, `Terminar`, `Borrar`, `Actualizar aquí`, borrar favorito/pendiente). El texto de ayuda siempre dice «Mantén…», nunca «Toca…».
- **Colores y contraste:**
  - Compartir la misma paleta `ExpressiveDark` (`Green90`, `Blue90`, `Violet90`, `Coral90`) entre `Theme.kt` del teléfono y `MaterialTheme` del reloj.
  - Semántica fija: verde = bien, ámbar = aviso, rojo = urgente; siempre acompañado de número o etiqueta (en pantalla y en widgets).
  - Colores oficiales del Metro: calcular texto blanco/negro por luminancia en botones de línea; sobre fondo negro, usar texto claro con indicador de color.
- **Tipografía (4 roles fijos):**
  - Cifra hero: `displayMedium` (o `displaySmall` para texto/saldo largo).
  - Unidad/subtítulo hero: `bodyMedium` en `onSurfaceVariant`.
  - Título de fila / dato `info`: `titleMedium`.
  - Subtítulo y `note`: `bodySmall` en `onSurfaceVariant`.
- **Iconografía (1 ícono = 1 idea):**
  - `Build` = mantenimiento/Bici Kit; `Assignment`/`Terminal` = tareas de agentes; `Favorite` = mimar/favorito afectivo; `Bedtime` = sueño/actividad; `Chat` = WhatsApp; `Contacts` = contacto; `CreditCard` = Tarjeta MI (en reloj y teléfono).
- **Lenguaje:**
  - Español de tú sin anglicismos ni jerga (`Consejo`, `Proyecto`, `batería`, plurales correctos); sin emojis sueltos; mismo verbo para lo mismo (`Listo`, `Terminar`, `Deshacer`, `Guardar`).
- **Pantalla redonda y AMOLED:**
  - Fondo negro en todo el reloj; blanco solo en `QrShowScreen` con `ScreenScaffold(timeText = {})`.
  - Toda pantalla fuera de `ToolList` (`Picker`, vistas personalizadas) lleva padding seguro (`≥ 28.dp` vertical, `≥ 18.dp` horizontal) y `TextOverflow.Ellipsis` en textos de 1 línea.
- **Reloj y teléfono:**
  - Misma paleta, mismo vocabulario («batería», «Tarjeta MI», «Rodadas») y `ShapeTile` + ícono consistente en todas las tarjetas de `HomeScreen`. Widgets respetan la misma regla de frescura que sus pantallas.

---

## Veredicto

JJAS Tools ya tiene una base sólida y coherente en sus listas y flujos clave, pero para sentirse una sola app necesita unificar la paleta entre reloj y teléfono, descargar «Koala y agentes» y alinear tonos, contrastes, íconos y textos en las pantallas de uso diario.
