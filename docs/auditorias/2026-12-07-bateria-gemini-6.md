> Estado (2026-12-07): arreglados H1–H6 (QR con brillo ligado al ciclo de vida, 30 s y fondo negro con recuadro blanco; lectura rápida de la tarjeta y sin reenvíos repetidos; una sola escritura y una sola vibración en Metro; rutas calculadas una vez; excepción de alarma exacta documentada en el boceto).

### Hallazgos (6.ª auditoría de batería — solo lo nuevo)

#### H1
- **ID:** D3 / U1
- **Severidad:** Media
- **Dónde:** [QrScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt#L208-L234)
- **Qué pasa:** `QrShowScreen` activa `view.keepScreenOn = true` y `screenBrightness = 1f` en `DisposableEffect(awake)` (con `delay(60_000)` en `LaunchedEffect(idx)`), pero no observa `ON_PAUSE`/`ON_STOP`: si pasa a segundo plano o se cubre la pantalla sin salir del back stack, `onDispose` no corre y el brillo máximo + `keepScreenOn` siguen activos hasta agotar los 60 s. Además se activan aunque `q == null` o `matrix == null`.
- **Costo estimado:** Pantalla AMOLED despierta al 100 % de brillo hasta 60 s por vista o toque.
- **Propuesta:** Activar el efecto solo si `matrix != null`, añadir `LifecycleEventObserver` para restaurar `keepScreenOn = false` y `screenBrightness = old` en `ON_PAUSE` (cancelando el temporizador), y acortar el límite por defecto a ~25-30 s (reiniciable al tocar).
- **Cómo verificarlo:** Con `QrShowScreen` abierta, ir a Home o cubrir la pantalla y revisar `adb shell dumpsys window windows | grep -E "mKeepScreenOn|screenBrightness"`.

#### H2
- **ID:** U3
- **Severidad:** Media
- **Dónde:** [QrScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt#L216-L239)
- **Qué pasa:** `Box(Modifier.fillMaxSize().background(Color.White)...)` (L226) pinta toda la esfera de blanco puro al 100 % de brillo (L216), aunque `QrCanvas` solo ocupa `0.54f` del ancho (L239).
- **Costo estimado:** ~40-50 % de píxeles blancos extra al brillo máximo durante hasta 60 s por visualización.
- **Propuesta:** Fondo `Color.Black` en el `Box` raíz (textos claros) y recuadro `Color.White` únicamente alrededor de `QrCanvas` con quiet zone (~8-12 dp).
- **Cómo verificarlo:** `adb shell screencap` y comparación de corriente en `adb shell dumpsys battery` / `power_supply` mostrando el mismo QR antes y después.

#### H3
- **ID:** R5 / A2 (teléfono)
- **Severidad:** Media
- **Dónde:** [MiCardProbe.kt](../../phone/app/src/main/java/com/jjas/tools/phone/metro/MiCardProbe.kt#L59-L180)
- **Qué pasa:** En cada toque de la Tarjeta MI, `probe(tag)` abre `IsoDep` para `desfire(it)` (L60, L79-123), lo cierra, reabre para `calypso(it)` (L61), obtiene el saldo en L162 (`found = bal`) y aun así barre `for (cla in listOf(0x00, 0x94)) for (sfi in 1..31)` (L167-180: 31-62+ APDUs extra) solo para registrar en `Log.i` y descartarlo.
- **Costo estimado:** Ráfaga evitable de ~35-70 transacciones RF NFC y CPU en cada lectura, prolongando el campo NFC activo y el riesgo de reintentos.
- **Propuesta:** Leer `calypso` (`SELECT` + `SV Get`) primero y salir en cuanto se obtenga el saldo; reservar el barrido DESFire y SFI 1..31 para modo diagnóstico o fallback.
- **Cómo verificarlo:** Medir duración y número de APDUs en `adb logcat -s MiCard` al acercar la tarjeta una vez.

#### H4
- **ID:** W1 / A1 (teléfono → reloj)
- **Severidad:** Media
- **Dónde:** [MiCardProbe.kt](../../phone/app/src/main/java/com/jjas/tools/phone/metro/MiCardProbe.kt#L26-L49), [MetroRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroRepo.kt#L150-L154) y [MetroRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroRepo.kt#L201-L210)
- **Qué pasa:** Cada disparo de `MiCardProbe.onTag` genera un `ts = System.currentTimeMillis()` nuevo y envía `PutDataMapRequest` con `.setUrgent()` (L35-47) sin debounce ni comprobar si cambió `cents`. Eso despierta el enlace BT/Data Layer y `MetroCardService` en el reloj (con `prefs.edit()...apply()` en `setFromCard`) aunque el saldo sea idéntico. Además `found` (L26) es estado mutable compartido en el singleton sin sincronización.
- **Costo estimado:** 1 despertar evitable del enlace Data Layer, del proceso del reloj y 1 escritura en disco por cada rebote o lectura repetida con igual saldo.
- **Propuesta:** Recordar `(lastCents, lastSentTs)` en `MiCardProbe` y omitir `sendToWatch` si `cents` no cambió dentro de una ventana de debounce (p. ej. 60 s), o quitar `.setUrgent()` sin cambio; convertir `found` en variable local.
- **Cómo verificarlo:** Acercar la tarjeta dos veces en 10 s y comprobar en `adb logcat` / `adb shell dumpsys activity services com.jjas.tools.wear/.metro.MetroCardService` que solo hay una sincronización.

#### H5
- **ID:** D1 (y divergencia diseño vs código)
- **Severidad:** Baja
- **Dónde:** [metro-boceto.md](../../docs/designs/metro-boceto.md#L75-L104) vs [MetroRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroRepo.kt#L163-L196) y [AndroidManifest.xml (wear)](../../phone/wear/src/main/AndroidManifest.xml#L7)
- **Qué pasa:** El boceto dice «una sola alarma inexacta (`setAndAllowWhileIdle`)» y cita `metro/MetroAlarm.kt`, pero el código declara `USE_EXACT_ALARM` y llama `am.setExactAndAllowWhileIdle(...)` en `MetroRepo.kt` (L167). Además, `MetroAlarm.notify` (L184) y `MetroAlarmReceiver.onReceive` (L193-196) disparan ambos la misma vibración.
- **Costo estimado:** 1 despertar exacto en Doze por viaje activo (bajo impacto real porque es único y se cancela al terminar, pero contradice el boceto y D1 sin excepción documentada).
- **Propuesta:** Documentar en [metro-boceto.md](../../docs/designs/metro-boceto.md) la excepción justificada a D1 (retraso de 27 min con alarma inexacta) y la ruta real `MetroRepo.kt`, o probar `setWindow` corta; dejar una sola vibración.
- **Cómo verificarlo:** Iniciar un viaje y comprobar `adb shell dumpsys alarm | grep -A3 com.jjas.tools.wear` (1 alarma activa, 0 tras terminar o al quedar 1 estación).

#### H6
- **ID:** U2 / A1
- **Severidad:** Baja
- **Dónde:** [MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L98-L210) y [MetroRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroRepo.kt#L88-L118)
- **Qué pasa:** `MetroScreen` (L98) y `MetroRouteScreen` (L173) ejecutan `findRoute(...)` en composición sin `remember`, y `MetroTripScreen` (L210) recalcula `stopsOf(r)` en cada recomposición. En `MetroRepo.startTrip` (L88-90), `charge(Fare.METRO)` hace un `prefs.edit()...apply()` seguido inmediatamente de otro `prefs.edit()...apply()`.
- **Costo estimado:** Ráfagas menores de CPU en hilo UI al navegar/avanzar estaciones y 1 escritura redundante a `SharedPreferences` al iniciar viaje.
- **Propuesta:** Envolver los cálculos en `remember(f)`, `remember(a, b)` y `remember(r)`, y fusionar cobro + guardado de viaje en un único `prefs.edit()...apply()`.
- **Cómo verificarlo:** Revisar recomposiciones en Layout Inspector y confirmar un solo `apply()` en `startTrip`.

#### Sin verificar (fuera de la lista de lectura)
- **U1 — `WavyRing`** ([MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L216)): sin verificar si mantiene animación continua en ambiente/segundo plano.
- **U3 — `ToolList`** ([MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt), [QrScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt)): sin verificar fondo negro AMOLED.

---

### Bien hecho
1. **Metro sin red ni sensores ([MetroData.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroData.kt), [MetroRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroRepo.kt)):** 100 % offline, sin GPS ni servicio en primer plano; alarma única con `requestCode` fijo (`71`) que se cancela al quedar 1 estación o en `finishTrip()`.
2. **Data Layer solo por empuje y filtrado estricto ([AndroidManifest.xml (wear)](../../phone/wear/src/main/AndroidManifest.xml#L77-L84), [MetroRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroRepo.kt#L201-L210)):** `MetroCardService` solo escucha `path="/metro/card"` y `setFromCard` descarta eventos antiguos (`ts <= balanceReadTs`).
3. **NFC del teléfono solo en primer plano y sin fugas ([MainActivity.kt (phone)](../../phone/app/src/main/java/com/jjas/tools/phone/MainActivity.kt#L22-L46)):** `enableReaderMode` solo en `onResume`, apagado junto con `unregisterReceiver(nfcOn)` en `onPause`, sin intent-filters NFC en manifiesto y usando `applicationContext`.
4. **QR memorizado y persistencia sobria ([QrScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/qr/QrScreens.kt#L65-L83)):** `encodeQr` memorizado con `remember(payload?.getOrNull())` y escrituras únicamente ante cambios del usuario.
5. **Tarjeta MI sin ticks periódicos ([MetroScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/metro/MetroScreens.kt#L279)):** `ago(ts)` se evalúa al componer sin bucles de refresco ni complicación con polling.

---

### Veredicto
**Aprobado con ajustes menores (0 hallazgos de severidad Alta):** lo nuevo no genera drenaje continuo en segundo plano ni usa red/GPS, pero conviene ligar el brillo/`keepScreenOn` de `QrShowScreen` al ciclo de vida y acotar su fondo blanco AMOLED, podar el barrido NFC y rebotes `.setUrgent()` en `MiCardProbe`, y alinear [metro-boceto.md](../../docs/designs/metro-boceto.md) con la alarma exacta de Metro.
