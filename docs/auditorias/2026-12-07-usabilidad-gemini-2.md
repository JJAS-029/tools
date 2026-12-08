> Estado (2026-12-07): arreglados los 6 Altos y los Medios/Bajos, salvo el #7 en lo de agrupar la CLABE de 4 en 4 (el usuario la pidió sin espacios).

# Auditoría de usabilidad (Wear OS + Tarjeta MI) — Alcance nuevo (Metro CDMX, QR, NFC)

Revisor Goldfish: [auditor_usabilidad.md](../../docs/reviewers/auditor_usabilidad.md) · Estándar: [usabilidad-wear.md](../../docs/standards/usabilidad-wear.md)

## Hallazgos

### 1.
- **ID:** `N1`
- **Severidad:** Alta
- **Dónde:** [MainActivity.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L99-L101) (y [L143](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L143)), [MetroRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroRepo.kt#L176-L179) y [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L209) (y [L244-L249](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L244-L249)) — flujo «En viaje» abierto desde la notificación «Bajas en la siguiente».
- **Qué vive el usuario:** Al tocar la notificación «Bajas en la siguiente» con la app cerrada, entra directo a `metrotrip` sin `metro` en la pila de navegación. Al bajarse y mantener «Terminar», el viaje se borra pero no sale de la pantalla y queda atorado en «Sin viaje en curso · Elige una ruta» sin botones.
- **Evidencia:** `MetroRepo.kt:177` (`.putExtra("route", "metrotrip")`), `MainActivity.kt:100` (`nav.navigate(startRoute) { launchSingleTop = true }`), `MainActivity.kt:143` (`MetroTripScreen(onDone = { nav.popBackStack("metro", inclusive = false) })`), `MetroScreens.kt:209` (`if (r == null) { info(spec, "Sin viaje en curso", "Elige una ruta"); return@ToolList }`).
- **Propuesta:** En `MainActivity.kt:143`, cambiar `onDone` a `if (!nav.popBackStack("metro", inclusive = false)) nav.popBackStack()` (o navegar a `"metro"` si no estaba en la pila).

### 2.
- **ID:** `E2`
- **Severidad:** Alta
- **Dónde:** [QrScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt#L115-L116), [L127-L140](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt#L127-L140) y [L151-L160](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt#L151-L160) — pantalla `QrAddScreen` (agregar QR paso a paso).
- **Qué vive el usuario:** Al agregar una CLABE (o Contacto), si se equivoca en un dígito el reloj le obliga a llenar primero Titular y Banco y luego borra todos los campos para empezar de cero; si cancela un paso para corregir o dejar en blanco un campo opcional (Titular, Banco o contraseña de Wi‑Fi abierta), vuelve a la lista de tipos sin botón para continuar y al tocar el tipo otra vez pierde lo escrito (además `remember` pierde el estado si el sistema recrea la pantalla tras `RemoteInput`).
- **Evidencia:** `QrScreens.kt:115-116` (`var type by remember { ... }`, `var values by remember { ... }`), `129` (`if (text == null) return@rememberLauncherForActivityResult`), `135` (`if (check.isFailure) { error = check.exceptionOrNull()?.message; values = emptyList(); return@rememberLauncherForActivityResult }`), `158` (`type = qt; values = emptyList(); error = null`).
- **Propuesta:** Usar `rememberSaveable`, validar cada campo al terminarlo (p. ej. CLABE en el paso 0 sin borrar los demás) y mostrar en `QrAddScreen` el paso actual con botones «Continuar», «Omitir» (en campos opcionales) y «Corregir anterior».

### 3.
- **ID:** `E1`
- **Severidad:** Alta
- **Dónde:** [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L227-L242) y [MetroRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroRepo.kt#L96-L104) (y [L120](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroRepo.kt#L120)) — pantalla `MetroTripScreen` (viaje en el vagón con una mano).
- **Qué vive el usuario:** Si con el movimiento del vagón toca dos veces «Llegué a la siguiente» por error, no hay forma de retroceder una estación: la cuenta queda mal y la alarma por tiempo se adelanta o se cancela (`left <= 1`), obligándolo a terminar y reiniciar el viaje (lo que vuelve a cobrar $5).
- **Evidencia:** `MetroRepo.kt:96-104` (solo existe `advance(now)` que hace `tripPos++` y `scheduleAlert(now)`), `MetroRepo.kt:120` (`if (left <= 1) { MetroAlarm.cancel(app); return }`).
- **Propuesta:** Añadir `stepBack(now: Long)` en `MetroRepo` (decremente `tripPos` y reprograme la alarma) y un botón secundario «Retroceder estación» (visible cuando `pos > 0`) en `MetroTripScreen`.

### 4.
- **ID:** `E4`
- **Severidad:** Alta
- **Dónde:** [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L231-L239) — pantalla `MetroTripScreen` (aviso al llegar a estación).
- **Qué vive el usuario:** En rutas donde después de un transbordo solo falta 1 estación para el destino (por ejemplo, transbordar en Balderas para bajar en Cuauhtémoc), al llegar a la estación de transbordo el reloj solo muestra «Bajas en la siguiente» y omite el aviso de «Cambia a la Línea X», haciendo que siga en el tren equivocado.
- **Evidencia:** `MetroScreens.kt:233-239`: la rama `nowLeft == 1 -> { ... "Bajas en la siguiente: ${stops.last().station}" }` se evalúa antes que `reached.transferHere -> { ... "Cambia a la ${line(nxt.line)?.name}" }`.
- **Propuesta:** Comprobar `reached.transferHere` antes que `nowLeft == 1`, y si ambos se cumplen mostrar un mensaje combinado (p. ej. `"Transborda a L1 dir. Observatorio · bajas en la siguiente"`).

### 5.
- **ID:** `E3`
- **Severidad:** Alta
- **Dónde:** [MiCardProbe.kt](../../phone/app/src/main/java/com/jjas/tools/phone/metro/MiCardProbe.kt#L37-L49), [MainActivity.kt (teléfono)](../../phone/app/src/main/java/com/jjas/tools/phone/MainActivity.kt#L35-L40) y [HomeScreen.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L127-L141) — tarjeta «Tarjeta MI» en el teléfono.
- **Qué vive el usuario:** Si tiene el NFC apagado, acerca la tarjeta y no pasa nada ni la pantalla le indica encenderlo; y cuando sí lee el saldo, la app muestra «enviado al reloj» antes de que `putDataItem` termine y silencia los errores en el log, dejándolo creer que su reloj se actualizó aunque falle o no haya reloj enlazado.
- **Evidencia:** `MiCardProbe.kt:37-38` (`_result.value = "Saldo leído: ... · enviado al reloj"; sendToWatch(ctx, cents, ts)`), `47-48` (`.addOnFailureListener { Log.w(TAG, "data layer: ${it.message}") }`), `phone/MainActivity.kt:36` (`NfcAdapter.getDefaultAdapter(this)?.enableReaderMode(...)` sin comprobar `isEnabled`).
- **Propuesta:** Mostrar en `MiCardCard` un aviso claro cuando NFC esté apagado o ausente; al leer, mostrar «enviando al reloj…» y cambiar a «enviado al reloj» en `addOnSuccessListener` o a un error en español en `addOnFailureListener`.

### 6.
- **ID:** `T1`
- **Severidad:** Alta
- **Dónde:** [QrScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt#L209-L210) y [L225-L228](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt#L225-L228) — pantalla `QrShowScreen` (mostrar QR a pantalla completa).
- **Qué vive el usuario:** En una tienda enseñando su CLABE, cualquier toque accidental en la pantalla (una manga o tocar para que no se apague) cambia al siguiente QR con un tick mínimo, arriesgando que escaneen o copien otra cuenta; además, si solo tiene 1 QR y pasan 60 s, tocar ya no vuelve a subir el brillo y debe salir y volver a entrar.
- **Evidencia:** `QrScreens.kt:210` (`LaunchedEffect(idx) { awake = true; delay(60_000); awake = false }`), `226-228` (`Modifier.fillMaxSize().background(Color.White).clickable(...) { if (items.size > 1) { idx = (idx + 1) % items.size; longBuzzShort(ctx) } }`).
- **Propuesta:** Hacer que tocar la pantalla solo reinicie los 60 s de brillo/pantalla encendida (con un contador `wakeTick++`), y mover el cambio entre QRs a la corona (`T4`) o a una acción explícita.

### 7.
- **ID:** `U3`
- **Severidad:** Media
- **Dónde:** [QrCalc.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrCalc.kt#L88) (y [L95-L96](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrCalc.kt#L95-L96)) y [QrScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt#L236-L245) — pantalla `QrShowScreen` (texto pequeño bajo el QR).
- **Qué vive el usuario:** Para dictar o leer su CLABE en una tienda, los 18 dígitos aparecen pegados sin espacios en `labelSmall` (fácil equivocarse de cifra), sin margen horizontal ni `ScreenScaffold(timeText = {})` para evitar que la hora del sistema o el bisel redondo recorten el texto *(el recorte exacto en pantalla redonda queda «sin verificar»)*, y el pie `"1/3 · toca"` usa `Color.Gray` sobre blanco (contraste ~3.5:1, insuficiente para texto pequeño, `C3`).
- **Evidencia:** `QrCalc.kt:96` (`"\n" + digits(at(0))`), `QrScreens.kt:236-244` (`Column(..., modifier = Modifier.padding(top = 14.dp))`, `Text(q.name, ..., maxLines = 1)` sin `overflow`, `Text("${idx + 1}/${items.size} · toca", color = Color.Gray, ...)`).
- **Propuesta:** Agrupar la CLABE cada 4 dígitos (`chunked(4).joinToString(" ")`), envolver `QrShowScreen` en `ScreenScaffold(timeText = {})`, agregar `padding(horizontal = 20.dp)` + `TextOverflow.Ellipsis` en el título, y cambiar `Color.Gray` por `Color.DarkGray`.

### 8.
- **ID:** `U4`
- **Severidad:** Media
- **Dónde:** [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L226) (y [L234-L239](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L234-L239)) y [MainActivity.kt (reloj)](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L140) — pantalla `MetroTripScreen`.
- **Qué vive el usuario:** Al llegar a un transbordo, la dirección terminal (`dir. Observatorio`) solo aparece unos segundos en un Toast y desaparece; como `MetroRouteScreen` fue sacada del historial (`popUpTo("metro")`), al mirar el reloj en los pasillos solo ve «Siguiente: estación» y «Línea X» sin saber qué andén tomar.
- **Evidencia:** `MetroScreens.kt:226` (`info(spec, "Siguiente: ${next.station}", "${line(next.line)?.name}" + if (next.transferHere) " · transbordo aquí" else "")`), `MainActivity.kt:140` (`popUpTo("metro") { inclusive = false }`).
- **Propuesta:** Incluir siempre la dirección del tramo en curso en el subtítulo de `MetroTripScreen` (p. ej. `"Línea 1 · dir. Observatorio"`), y al acercarse a un transbordo indicar la línea y dirección del siguiente tramo.

### 9.
- **ID:** `T3`
- **Severidad:** Media
- **Dónde:** [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L179-L180) — pantalla `MetroRouteScreen`.
- **Qué vive el usuario:** Cada tramo de la ruta se dibuja como un botón relleno con el color de la línea (igual que en el selector de líneas), pero su `onClick` está vacío; el usuario lo toca esperando iniciar el viaje o ver las estaciones y no pasa nada.
- **Evidencia:** `MetroScreens.kt:179-180`: `lineButton(spec, line(leg.line)!!, "${line(leg.line)!!.name} dir. ${leg.toward}", "${leg.stops} est. · hasta ${leg.to}") {}`.
- **Propuesta:** Mostrar los tramos con un elemento informativo no clickeable (con el color/insignia de la línea) para que solo «Empezar viaje» y «Guardar favorito» parezcan botones.

### 10.
- **ID:** `E3`
- **Severidad:** Media
- **Dónde:** [MetroRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroRepo.kt#L163-L169) y [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L250) — aviso por tiempo en `MetroTripScreen`.
- **Qué vive el usuario:** La pantalla le promete «Vibra una estación antes: al tocar o por tiempo», pero si no tiene permiso de alarmas exactas, el reloj programa en silencio una alarma inexacta (que según el propio comentario llegó a retrasarse 27 minutos en pruebas) y puede avisarle cuando ya se pasó de estación.
- **Evidencia:** `MetroRepo.kt:164,167-168` (`if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(...) else am.setAndAllowWhileIdle(...)`), `MetroScreens.kt:250` (`info(spec, "Aviso al bajar", "Vibra una estación antes: al tocar o por tiempo")`).
- **Propuesta:** Si `!am.canScheduleExactAlarms()`, avisarlo en `MetroTripScreen` («Aviso por tiempo aproximado: activa alarmas exactas en Ajustes») con un toque para abrir ajustes.

### 11.
- **ID:** `E3`
- **Severidad:** Media
- **Dónde:** [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L262-L271) y [L282-L291](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L282-L291) — pantalla `MetroCardScreen`.
- **Qué vive el usuario:** Al dictar el saldo, si el reloj transcribe palabras sin dígitos (p. ej. «cincuenta pesos»), se cierra en silencio sin aviso; al tocar «Cobrar Metro» con saldo `$0.00`, vibra como confirmación sin avisar que no hay saldo; y sin el teléfono la única forma de actualizar tras recargar es calcular y escribir el total a mano (`T2`).
- **Evidencia:** `MetroScreens.kt:264` (`val pesos = Regex("""\d+(?:[.,]\d{1,2})?""").find(t)... ?: return@rememberLauncherForActivityResult`), `269-270` (`haptics.performHapticFeedback(HapticFeedbackType.Confirm); if (MetroRepo.charge(f)) ...`), `288-291` (solo `RemoteInput`).
- **Propuesta:** Mostrar un `Toast` cuando el texto dictado no contenga un número válido y cuando se intente cobrar sin saldo suficiente; añadir una acción rápida de recarga con montos sugeridos o `Picker` con corona (`+$20`, `+$50`, `+$100`).

### 12.
- **ID:** `E2`
- **Severidad:** Media
- **Dónde:** [MiCardProbe.kt](../../phone/app/src/main/java/com/jjas/tools/phone/metro/MiCardProbe.kt#L24-L25), [L60-L61](../../phone/app/src/main/java/com/jjas/tools/phone/metro/MiCardProbe.kt#L60-L61), [L167-L180](../../phone/app/src/main/java/com/jjas/tools/phone/metro/MiCardProbe.kt#L167-L180) y [HomeScreen.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L134-L137) — tarjeta «Tarjeta MI» en el teléfono.
- **Qué vive el usuario:** Al cerrar y reabrir la app del teléfono desaparece el último saldo leído; mientras está abierta muestra el monto sin fecha/hora (descartando `ts`), lo que confunde si el reloj ya descontó viajes (`E4`). Además, al acercar la tarjeta no muestra «Leyendo…» ni feedback y ejecuta sondeos extra de depuración (`desfire` antes de `calypso` y 31–62 `READ RECORD` después de ya tener el saldo), alargando el tiempo que debe sostenerla sin moverla.
- **Evidencia:** `MiCardProbe.kt:24` (`MutableStateFlow<Pair<Int, Long>?>(null)` solo en memoria), `HomeScreen.kt:134` (`bal?.let { (cents, _) ->`), `MiCardProbe.kt:60-61,167-180`.
- **Propuesta:** Persistir último `cents` y `ts` en `SharedPreferences`, mostrar cuándo se leyó en `MiCardCard`, indicar «Leyendo tarjeta…» al detectar el tag y terminar la lectura en cuanto `found != null`.

### 13.
- **ID:** `E4`
- **Severidad:** Media
- **Dónde:** [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L183-L185) y [MetroRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroRepo.kt#L130-L132) — pantalla `MetroRouteScreen`.
- **Qué vive el usuario:** Si tiene entre `$0.00` y `$4.99` en su Tarjeta MI, el botón «Empezar viaje» dice «Cobra $5.00 · quedan $0.00» sin advertirle que no le alcanza para el pasaje.
- **Evidencia:** `MetroScreens.kt:184`: `if (bal < 0) "Avisa al bajar" else "Cobra ${money(Fare.METRO.cents)} · quedan ${money((bal - Fare.METRO.cents).coerceAtLeast(0))}"`.
- **Propuesta:** Cuando `bal in 0 until Fare.METRO.cents`, mostrar `"Saldo insuficiente (${money(bal)}) · recarga"` en el subtítulo y no descontar si no alcanza.

### 14.
- **ID:** `U2`
- **Severidad:** Baja
- **Dónde:** [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L161) y [L214-L228](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L214-L228) — pantallas `MetroPickStationScreen` y `MetroTripScreen`.
- **Qué vive el usuario:** En el selector de estación, el botón inferior «Elegir {estación}» en 1 línea sin padding horizontal ni puntos suspensivos puede recortarse en el borde redondo con nombres largos («Deportivo 18 de Marzo», «Constitución de 1917»); y en `MetroTripScreen`, el anillo de `96.dp` más el bloque «Siguiente» empujan «Llegué a la siguiente» hacia el borde inferior (`U1`) *(ambos ajustes visuales en esfera redonda quedan «sin verificar» en hardware real)*.
- **Evidencia:** `MetroScreens.kt:161` (`Button(..., label = { Text("Elegir ${ln.stations[state.selectedOptionIndex]}", maxLines = 1) })`), `215-228` (`Box(Modifier.fillMaxWidth().height(96.dp))` seguido de `info` y luego `action("Llegué a la siguiente")`).
- **Propuesta:** Dejar el botón del selector como `"Elegir"` (la estación ya se destaca en el `Picker`) o agregar `padding(horizontal = 24.dp) + TextOverflow.Ellipsis`, y reducir el alto del anillo en `MetroTripScreen` (p. ej. `76.dp`) para asegurar que «Llegué a la siguiente» quede visible sin scroll.

### 15.
- **ID:** `N3`
- **Severidad:** Baja
- **Dónde:** [MetroRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroRepo.kt#L181), [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L116) (y [L182](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L182), [L279-L280](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L279-L280)) y [HomeScreen.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L136) — notificación del Metro y textos de saldo/ruta.
- **Qué vive el usuario:** Cuando vibra el aviso al bajar en el vagón, la notificación muestra un ícono de bicicleta en lugar de tren; además se leen textos como «1 viajes de Metro» y «1 transbordo(s)».
- **Evidencia:** `MetroRepo.kt:181` (`.setSmallIcon(R.drawable.ic_stat_bike)`), `MetroScreens.kt:116` (`"${tripsLeft(b)} viajes de Metro"`), `182` (`"${r.transfers} transbordo(s)"`), `HomeScreen.kt:136` (`"${cents / 500} viajes de Metro"`).
- **Propuesta:** Usar un ícono de tren en la notificación del Metro y pluralizar correctamente («1 viaje» / «N viajes», «1 transbordo» / «N transbordos»).

---

## Bien hecho

1. **Favoritos y «Repetir» a 2 toques, 100 % offline (`N2`, `C2`):** [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L93-L107) prioriza viaje activo, favoritos y última ruta; todo el ruteo corre sin red en [MetroData.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroData.kt).
2. **Persistencia del viaje y de los QR en el reloj (`E2`):** [MetroRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroRepo.kt#L55-L61) y [QrScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt#L65-L83) conservan viaje, posición, favoritos, saldo y códigos QR localmente.
3. **Selector de estación con corona sin bucle artificial y colores legibles (`T4`, `C3`):** `MetroPickStationScreen` ([MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L138-L154)) desactiva `shouldRepeatOptions` con `FocusRequester` para la corona, y `lineButton` ([L72-L73](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L72-L73)) usa texto negro sobre tonos pastel con buen contraste.
4. **Protección contra borrados accidentales y privacidad en la lista de QR (`E1`, `U2`):** Borrar un QR o terminar un viaje activo requiere mantener presionado ([QrScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt#L186-L192), [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L244-L249)), y `qrHint` ([QrCalc.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrCalc.kt#L75-L84)) solo muestra los últimos 4 dígitos de CLABE y WhatsApp.
5. **Reconexión automática del lector NFC y regla «el saldo real gana» (`E4`, `C2`):** [MainActivity.kt (teléfono)](../../phone/app/src/main/java/com/jjas/tools/phone/MainActivity.kt#L22-L26) detecta cuando enciendes NFC sin reiniciar la app, [MiCardProbe.kt](../../phone/app/src/main/java/com/jjas/tools/phone/metro/MiCardProbe.kt#L46) envía con `DataClient` + `setUrgent()`, y `MetroRepo.setFromCard` ([MetroRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroRepo.kt#L150-L154)) evita sobrescribir lecturas más nuevas usando el timestamp.

---

## Veredicto

La base está bien pensada para usarse rápido y sin red en el reloj, pero antes de confiar en ella a diario hay que corregir 6 fallos críticos: la pantalla vacía al terminar un viaje abierto desde notificación, la falta de deshacer en «Llegué a la siguiente», el aviso de transbordo omitido cuando falta una estación, la pérdida de campos al crear un QR, el cambio accidental de QR al tocar la pantalla y la falsa confirmación/silencio de NFC en el teléfono.
