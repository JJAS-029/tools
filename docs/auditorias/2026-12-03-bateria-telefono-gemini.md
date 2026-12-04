> Estado (2026-12-03): tras esta auditoría la app quedó solo con Rodadas (se quitó el puente Huawei, música/Spotify, cámara, clima y tipo de cambio: hallazgos 1.2, 1.3, 1.6, 1.7, 1.8 y el código muerto desaparecen). Se arreglaron 1.1, 1.4 y 1.5 en RideSync/HomeScreen.

Inicié la auditoría Goldfish sobre los 22 archivos de la app del teléfono usando el estándar [bateria-wear.md](../../docs/standards/bateria-wear.md) y el perfil [auditor_bateria.md](../../docs/reviewers/auditor_bateria.md). Te entrego el reporte en cuanto termine.
Auditoría Goldfish completada (Ronda 1 — [auditor_bateria.md](../../docs/reviewers/auditor_bateria.md) contra [bateria-wear.md](../../docs/standards/bateria-wear.md) adaptado a teléfono Android 17 / Galaxy S23; estado: **completado**, sin ediciones).

## 1. Hallazgos

### 1.1 `RideSync`: despertar horario con `setUrgent()`, relectura O(N) y escritura/envío sin cambios
- **ID:** `W1`, `A1`, `A2`, `D4`, `R3`
- **Severidad:** Alta
- **Dónde:** [RideSync.kt](../../phone/app/src/main/java/com/jjas/tools/phone/rides/RideSync.kt#L63-L70), [RideSync.kt](../../phone/app/src/main/java/com/jjas/tools/phone/rides/RideSync.kt#L87-L127), [MainActivity.kt](../../phone/app/src/main/java/com/jjas/tools/phone/MainActivity.kt#L35)
- **Qué pasa:** `MainActivity.onCreate` programa `RideWorker` cada hora sin constraints (incluso sin permiso de Health Connect). Cada ejecución lee **todas** las sesiones desde el origen (`TimeRangeFilter.after(from)`), corre `hc.aggregate()` por cada rodada histórica, siempre ejecuta `prefs.edit().putString("known", ...).apply()` y llama `sendToWatch()`, que agrega `ts = System.currentTimeMillis()` y `.setUrgent()` forzando envío al reloj aunque no haya rodadas nuevas.
- **Costo estimado:** 24 despertares/día de CPU + lecturas crecientes en Health Connect + escritura en disco + transmisión Bluetooth/GMS `setUrgent()` que también despierta al reloj cada hora.
- **Propuesta:** Programar `RideWorker` solo con permiso concedido, cada 6–12 h (el reloj ya pide por push vía `RideAskService`) y `requiresBatteryNotLow = true`; leer de forma incremental (`getChanges` o desde el último `end`); comparar `known` antes de escribir en `SharedPreferences` o llamar `sendToWatch()`, y quitar `ts` y `.setUrgent()` en sincronizaciones periódicas.
- **Cómo verificarlo:** `adb shell dumpsys jobscheduler`, `adb shell dumpsys batterystats --charged com.jjas.tools.phone` y verificar en logcat que sin rodadas nuevas no se llama `putDataItem`.

### 1.2 `MediaListenerService` + `MediaRepository`: proceso residente 24/7 para un puente desconectado
- **ID:** `D2`, `S1`, `A2`
- **Severidad:** Alta
- **Dónde:** [AndroidManifest.xml](../../phone/app/src/main/AndroidManifest.xml#L95-L103), [MediaListenerService.kt](../../phone/app/src/main/java/com/jjas/tools/phone/media/MediaListenerService.kt#L11-L20), [MediaRepository.kt](../../phone/app/src/main/java/com/jjas/tools/phone/media/MediaRepository.kt#L62-L76), [MediaRepository.kt](../../phone/app/src/main/java/com/jjas/tools/phone/media/MediaRepository.kt#L114-L164), [WatchLink.kt](../../phone/app/src/main/java/com/jjas/tools/phone/bridge/WatchLink.kt#L32-L35)
- **Qué pasa:** Con acceso a notificaciones, Android mantiene `MediaListenerService` vivo permanentemente y `MediaRepository` escucha todas las sesiones multimedia sin condición de parada. Cada cambio de reproducción/volumen dispara IPCs (`getApplicationInfo`, `getStreamVolume`) y serialización JSON hacia `WatchLink.send()`, que es un stub en memoria.
- **Costo estimado:** Proceso residente 24/7 + despertares de CPU/IPC en cada canción, video corto o cambio de volumen, sin beneficio real.
- **Propuesta:** Eliminar `MediaListenerService` y `MediaRepository` (Wear OS ya controla medios de forma nativa); si se conserva para pruebas, poner `android:enabled="false"` o enlazarlo solo en primer plano (`onStart`/`onStop`).
- **Cómo verificarlo:** `adb shell dumpsys activity services com.jjas.tools.phone` (confirmar que no queda activo en segundo plano) y `dumpsys batterystats`.

### 1.3 `CameraActivity`: `FLAG_KEEP_SCREEN_ON` y cámara sin timeout de inactividad
- **ID:** `D2`, `D3`, `S1`
- **Severidad:** Alta
- **Dónde:** [CameraActivity.kt](../../phone/app/src/main/java/com/jjas/tools/phone/camera/CameraActivity.kt#L119-L128), [CameraActivity.kt](../../phone/app/src/main/java/com/jjas/tools/phone/camera/CameraActivity.kt#L152-L158)
- **Qué pasa:** Activa `setShowWhenLocked(true)`, `setTurnScreenOn(true)` y `FLAG_KEEP_SCREEN_ON` junto con `LifecycleCameraController` sin temporizador de cierre. Si queda abierta sin recibir `cam.close`, la pantalla nunca se apaga y `onStop()` nunca libera la cámara.
- **Costo estimado:** Pantalla + sensor de cámara + ISP + GPU encendidos indefinidamente hasta agotar la batería.
- **Propuesta:** Eliminar `CameraActivity` si se retira el puente Huawei; si se conserva, agregar un timeout de inactividad (2–3 min sin interacción ni grabación) que llame `finish()`.
- **Cómo verificarlo:** Dejar `CameraActivity` inactiva hasta el timeout y verificar cierre automático con `adb shell dumpsys power` y `dumpsys media.camera`.

### 1.4 `RideSync.soon()`: 3 trabajos independientes sin cancelación tras éxito
- **ID:** `D4`, `R4`
- **Severidad:** Media
- **Dónde:** [RideSync.kt](../../phone/app/src/main/java/com/jjas/tools/phone/rides/RideSync.kt#L130-L144)
- **Qué pasa:** Ante `/bike/ask`, `soon()` encola `rides-2`, `rides-10` y `rides-30` (2, 10 y 30 min). Aunque `rides-2` encuentre y envíe la rodada, `rides-10` y `rides-30` siguen ejecutándose.
- **Costo estimado:** 2 despertares de CPU + lecturas completas a Health Connect + envíos `setUrgent()` sobrantes por cada petición del reloj.
- **Propuesta:** Si `sync()` detecta rodadas nuevas (`added > 0`), cancelar `rides-10` y `rides-30` con `cancelUniqueWork` (o usar un solo worker con `Result.retry()` y backoff).
- **Cómo verificarlo:** Disparar `/bike/ask` con rodada disponible y confirmar en `adb shell dumpsys jobscheduler` que `rides-10` y `rides-30` se cancelan tras `rides-2`.

### 1.5 `HomeScreen` (`RidesCard`): `LaunchedEffect(Unit)` dentro de `LazyColumn` sincroniza al hacer scroll
- **ID:** `U2`, `W1`
- **Severidad:** Media
- **Dónde:** [HomeScreen.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L115-L129), [HomeScreen.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L329-L338)
- **Qué pasa:** `RidesCard` corre `LaunchedEffect(Unit) { sync.refreshAccess(ctx); if (...) sync.sync(ctx) }` dentro de un ítem de `LazyColumn`. Cada vez que la tarjeta sale y vuelve a entrar en pantalla al hacer scroll, relanza `sync.sync(ctx)` completo.
- **Costo estimado:** Ráfagas de lecturas en Health Connect y envíos Bluetooth `setUrgent()` solo por desplazarse en la UI.
- **Propuesta:** Mover el disparo inicial a un `LaunchedEffect(Unit)` fuera del `LazyColumn` (o en `MainActivity`) y dejar re-sincronización solo al pulsar el botón.
- **Cómo verificarlo:** Hacer scroll arriba/abajo repetidamente vigilando `adb logcat -s RideSync`.

### 1.6 `SpotifyApi` / `SpotifyAuth`: sondeo fijo de 2 s sin backoff, timeouts altos y sin `disconnect()`
- **ID:** `R4`, `R1`
- **Severidad:** Media *(acotado al simulador de `HomeScreen`)*
- **Dónde:** [SpotifyApi.kt](../../phone/app/src/main/java/com/jjas/tools/phone/spotify/SpotifyApi.kt#L16-L32), [SpotifyApi.kt](../../phone/app/src/main/java/com/jjas/tools/phone/spotify/SpotifyApi.kt#L79-L87), [SpotifyAuth.kt](../../phone/app/src/main/java/com/jjas/tools/phone/spotify/SpotifyAuth.kt#L107-L121), [SpotifyRepository.kt](../../phone/app/src/main/java/com/jjas/tools/phone/spotify/SpotifyRepository.kt#L22-L46)
- **Qué pasa:** `findDevice()` sondea `/me/player/devices` con `repeat(12) { Thread.sleep(2_000) ... }` (hasta 13 peticiones seguidas bloqueando hilo). Las conexiones usan timeouts de 10 s / 15 s, no llaman `conn.disconnect()` en `finally` y `handle()` no bloquea llamadas concurrentes.
- **Costo estimado:** Radio en alta potencia durante 24 s+ en reintentos fijos si Spotify no responde.
- **Propuesta:** Si se conserva el módulo, usar `delay` con backoff exponencial (máx. 4–5 intentos), timeouts ~6 s, `finally { conn.disconnect() }` y guarda contra concurrencia.
- **Cómo verificarlo:** Disparar «Reproducir» con Spotify cerrado y medir peticiones/sockets en Network Inspector o logcat.

### 1.7 `FxRepository` y `WeatherRepository`: red automática en `onCreate`, sin guarda de concurrencia ni TTL en clima
- **ID:** `A1`, `R4`
- **Severidad:** Media
- **Dónde:** [FxRepository.kt](../../phone/app/src/main/java/com/jjas/tools/phone/fx/FxRepository.kt#L33-L64), [WeatherRepository.kt](../../phone/app/src/main/java/com/jjas/tools/phone/brief/WeatherRepository.kt#L59-L80), [MainActivity.kt](../../phone/app/src/main/java/com/jjas/tools/phone/MainActivity.kt#L31)
- **Qué pasa:** `MainActivity.onCreate` dispara `FxRepository.init(this)`, que abre un `Thread` HTTP automático si pasaron >6 h (y repite en cada rotación si no hay red). Ambos repositorios escriben `SharedPreferences.apply()` aunque el dato no cambie, no evitan llamadas concurrentes y `WeatherRepository` no tiene TTL.
- **Costo estimado:** Despertares evitables de radio al abrir o rotar la app para tarjetas de simulador sin reloj.
- **Propuesta:** Quitar la consulta automática en `init()` (o retirar ambos módulos con el puente Huawei), añadir guarda `if (loading) return`, TTL en clima (15–30 min) y escribir en prefs solo si cambió el valor.
- **Cómo verificarlo:** Abrir/rotar la app con caché >6 h en modo avión o red activa mirando Network Inspector.

### 1.8 UI Compose: recomposición cada segundo en video, `PolygonShape` por recomposición, `collectAsState()` y fondo no `#000000`
- **ID:** `U2`, `U3`
- **Severidad:** Baja
- **Dónde:** [CameraActivity.kt](../../phone/app/src/main/java/com/jjas/tools/phone/camera/CameraActivity.kt#L307-L308), [CameraActivity.kt](../../phone/app/src/main/java/com/jjas/tools/phone/camera/CameraActivity.kt#L345-L366), [HomeScreen.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L216), [HomeScreen.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L301), [Color.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/theme/Color.kt#L19)
- **Qué pasa:** `recSecs.longValue` se lee en la raíz de `CameraScreen` recomponiendo toda la pantalla cada segundo; `M3Shapes.cookie(6)` instancia un `PolygonShape` nuevo por recomposición; `HomeScreen` usa `collectAsState()` en vez de `collectAsStateWithLifecycle()`; `Surface0` es `#0E120F` en lugar de `#000000`.
- **Costo estimado:** Bajo; consumo extra de CPU/GPU en primer plano y leve extra en panel AMOLED.
- **Propuesta:** Aislar el contador de grabación en su propio composable, cachear `Cookie6` en [ExpressiveShapes.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/ExpressiveShapes.kt#L42-L60), migrar a `collectAsStateWithLifecycle()` y usar `Color.Black` si se busca ahorro máximo AMOLED.
- **Cómo verificarlo:** Conteo de recomposiciones en Layout Inspector grabando video y comprobación visual del fondo `#000000`.

*Notas de alcance:* `R2`, `R5`, `S2`, `S3`, `W2`, `W3` no aplican (sin `requestNetwork`, sin barrido de red, sin GPS/sensores directos ni widgets en el teléfono). **Sin verificar (`M1`):** trazas reales en Galaxy S23 (`dumpsys batterystats`, frecuencia real de `VideoRecordEvent.Status` y permisos efectivamente concedidos).

---

## 2. Código muerto / sin uso

- **Puente Huawei Watch Fit 3 completo (nunca conectado):** [WatchLink.kt](../../phone/app/src/main/java/com/jjas/tools/phone/bridge/WatchLink.kt#L15-L53) (`send()` es un `TODO` en memoria) y [Protocol.kt](../../phone/app/src/main/java/com/jjas/tools/phone/bridge/Protocol.kt#L6-L19). Con ellos son huérfanos todos los módulos que solo hablan con `WatchLink`/simulador:
  - [MediaListenerService.kt](../../phone/app/src/main/java/com/jjas/tools/phone/media/MediaListenerService.kt) y [MediaRepository.kt](../../phone/app/src/main/java/com/jjas/tools/phone/media/MediaRepository.kt)
  - [CameraActivity.kt](../../phone/app/src/main/java/com/jjas/tools/phone/camera/CameraActivity.kt) y [CameraRepository.kt](../../phone/app/src/main/java/com/jjas/tools/phone/camera/CameraRepository.kt)
  - [SpotifyApi.kt](../../phone/app/src/main/java/com/jjas/tools/phone/spotify/SpotifyApi.kt), [SpotifyAuth.kt](../../phone/app/src/main/java/com/jjas/tools/phone/spotify/SpotifyAuth.kt), [SpotifyParse.kt](../../phone/app/src/main/java/com/jjas/tools/phone/spotify/SpotifyParse.kt) y [SpotifyRepository.kt](../../phone/app/src/main/java/com/jjas/tools/phone/spotify/SpotifyRepository.kt)
  - [FxRepository.kt](../../phone/app/src/main/java/com/jjas/tools/phone/fx/FxRepository.kt) y [WeatherRepository.kt](../../phone/app/src/main/java/com/jjas/tools/phone/brief/WeatherRepository.kt)
  - Tarjetas simuladoras y textos `"Watch Fit 3"` / `"modo simulado"` en [HomeScreen.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L142-L146).
- **Código estrictamente inalcanzable (cero referencias):**
  - Ramas `"ping"` y `"media.get"` en [WatchLink.kt](../../phone/app/src/main/java/com/jjas/tools/phone/bridge/WatchLink.kt#L42-L43).
  - Ramas `"cam.mode"`, `"cam.flip"`, `"cam.close"` en [CameraRepository.kt](../../phone/app/src/main/java/com/jjas/tools/phone/camera/CameraRepository.kt#L35-L44) y `closeFromWatch()` en [CameraActivity.kt](../../phone/app/src/main/java/com/jjas/tools/phone/camera/CameraActivity.kt#L232-L239).
  - Rama `"vol"` numérica en [MediaRepository.kt](../../phone/app/src/main/java/com/jjas/tools/phone/media/MediaRepository.kt#L176-L181).
  - Propiedad `Playlist.uri` en [SpotifyParse.kt](../../phone/app/src/main/java/com/jjas/tools/phone/spotify/SpotifyParse.kt#L10).
  - `Green40` en [Color.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/theme/Color.kt#L9) y 7 imports sin uso en [HomeScreen.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L3-L65).
- **Permisos y dependencias sobrantes:**
  - Totalmente sin uso hoy: `POST_NOTIFICATIONS` y `ACCESS_NETWORK_STATE` en [AndroidManifest.xml](../../phone/app/src/main/AndroidManifest.xml#L11-L12); `ui-tooling-preview` (sin `@Preview`) en [build.gradle.kts](../../phone/app/build.gradle.kts#L58).
  - Sobran al retirar el puente Huawei: `INTERNET`, `CAMERA`, `RECORD_AUDIO`, `SYSTEM_ALERT_WINDOW`, `QUERY_ALL_PACKAGES`, `CameraActivity` y `MediaListenerService` en [AndroidManifest.xml](../../phone/app/src/main/AndroidManifest.xml#L5-L28) / [L88-L103](../../phone/app/src/main/AndroidManifest.xml#L88-L103), más `camera-*` y `material-icons-extended` en [build.gradle.kts](../../phone/app/build.gradle.kts#L63-L68).

---

## 3. Bien hecho

1. **Push desde el reloj vía `WearableListenerService`** ([RideSync.kt](../../phone/app/src/main/java/com/jjas/tools/phone/rides/RideSync.kt#L147-L151), [AndroidManifest.xml](../../phone/app/src/main/AndroidManifest.xml#L79-L86)): filtra por `/bike` sin mantener un servicio propio escuchando (**R3**).
2. **`WorkManager` con `ExistingPeriodicWorkPolicy.KEEP`** ([RideSync.kt](../../phone/app/src/main/java/com/jjas/tools/phone/rides/RideSync.kt#L124-L127)): evita alarmas exactas (**D1**) y evita reiniciar el periodo en cada apertura.
3. **Sin GPS directo ni animaciones infinitas** ([RideSync.kt](../../phone/app/src/main/java/com/jjas/tools/phone/rides/RideSync.kt#L95-L103), [HomeScreen.kt](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L172)): reutiliza Health Connect (**S2/S3**) y todas las animaciones son finitas (**U1**).
4. **Cámara ligada al ciclo de vida** ([CameraActivity.kt](../../phone/app/src/main/java/com/jjas/tools/phone/camera/CameraActivity.kt#L147-L153)): `bindToLifecycle(this)` y `activeRec?.stop()` en `onDestroy()` liberan hardware al cerrarse.
5. **Timeouts cortos (6 s) y `conn.disconnect()` en `finally`** en [WeatherRepository.kt](../../phone/app/src/main/java/com/jjas/tools/phone/brief/WeatherRepository.kt#L94-L104) y [FxRepository.kt](../../phone/app/src/main/java/com/jjas/tools/phone/fx/FxRepository.kt#L91-L103).

---

## 4. Veredicto

La app del teléfono **no cumple el estándar de batería** porque mantiene un `NotificationListenerService` residente 24/7 para un puente Huawei muerto (`WatchLink`) y porque `RideSync` despierta CPU, Health Connect y Data Layer con `setUrgent()` cada hora (y al hacer scroll) incluso sin rodadas nuevas; eliminar el código muerto de Huawei y sincronizar rodadas solo cuando haya cambios borrará casi todo el gasto en segundo plano.
