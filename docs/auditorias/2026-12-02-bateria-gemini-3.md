# Tercera auditoría de batería (Gemini + EGM), 2026-12-02

## Estado de los arreglos (tanda 5, 2026-12-02)
- **A1:** el tope de 6 h se revisa al inicio de cada vuelta y dentro del canal en vivo; los latidos con un agente
  aún trabajando mantienen el canal abierto (ya no se cierra y reabre cada 90 s).
- **A2:** `DeskRepo.blockingIo()`: vigilante `UNDISPATCHED` + cierre idempotente (`AtomicBoolean`); la cancelación
  se relanza (`ensureActive`).
- **A3:** `answer()` y `send()` no salen por Bluetooth (sin Wi‑Fi → OFFLINE) y usan `blockingIo`, así el tope de 7 s
  de `AnswerReceiver` sí corta la conexión.
- **M1:** la pantalla no abre un segundo canal si «Avisarme» ya escucha (`liveOpen`); reinicia al cambiar de PC;
  el estado de la UI se actualiza en el hilo principal.
- **M3:** el ciclo de «Avisarme» se relanza si no está activo (`loopJob`) y suelta su Wi‑Fi al terminar.
- **M4:** si el sistema destruye la Rodada, `Ride.live` vuelve a inactivo.
- Verificado en el reloj: 1 conexión en vivo con la pantalla abierta, 0 al salir, 1 al volver.

### 1. Estado de hallazgos N1–N16

**Resumen:** **6 resueltos** (N1, N3, N4, N11, N12, N16) · **8 parciales** (N2, N5, N6, N7, N8, N9, N10, N15) · **2 sin resolver** (N13, N14).

| ID | Estado | Evidencia en código |
|---|---|---|
| **N1** | **resuelto** | [DeskService.kt:127-133, 185-200](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L127-L200) usa `wifiHeld` + `dropWifi()`/`acquireWifi()` sin `finally { holdWifi() }`; [DeskRepo.kt:60-62, 160-189](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L160-L189) sincroniza `holdWifi`/`releaseWifi` con `@Synchronized`/`@Volatile`. *(Casos borde nuevos: **M2**, **M3**).* |
| **N2** | **parcial** | Arreglados `connectTimeout=4 s` / `readTimeout=60 s`, salida con `waitWifi()==null`, `responseCode==200`, `closer` y pausa 2 min ([DeskRepo.kt:207-215, 281-292](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L281-L292)). **Pendiente:** el vigilante `closer` tiene carreras, traga la cancelación y compite en `disconnect()` (**A2**). |
| **N3** | **resuelto** | [wear-energia.md:40-45](../../docs/designs/wear-energia.md#L40-L45) refleja la pantalla única «Koala y agentes» ([DeskScreens.kt:113-155](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L113-L155), [MainActivity.kt:105-107](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L105-L107)). |
| **N4** | **resuelto** | [RideService.kt:111-127](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideService.kt#L111-L127) actualiza `anchor` y `movedAt` solo si `l.meters - anchor >= 20.0` usando reloj real. |
| **N5** | **parcial** | `onDestroy()` llama `endExerciseAsync()` ([RideService.kt:201](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideService.kt#L201)) y `stop()` siempre llega a `finish()` ([L130-133](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideService.kt#L130-L133)). **Pendiente:** `onDestroy()` no resetea `Ride.live`, `onRegistrationFailed` solo loguea y `stop()` duerme 10 s aunque falle `endExerciseAsync()` (**M4**). |
| **N6** | **parcial** | `dictate`, `typeServer` ([DeskScreens.kt:166-181, 206-209](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L166-L209)) y [AnswerReceiver.kt:22-34](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/AnswerReceiver.kt#L22-L34) piden/sueltan Wi‑Fi; `fetch`/`stream`/`post` abortan sin Wi‑Fi. **Pendiente:** `answer()` y `send()` siguen llamando `open(waitWifi(), ...)` sin comprobar `null` y `withTimeoutOrNull(7_000)` no corta I/O bloqueante (**A3**). |
| **N7** | **parcial** | Parada de 30 min offline hecha ([DeskService.kt:105-113, 211](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L105-L113)). **Pendiente:** `MAX_RUN_MS` (6 h) queda anulado con SSE (**A1**), y offline sigue fijo en 3 min ([L124, 227](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L124-L125)) sin backoff exponencial. |
| **N8** | **parcial** | SSE en pantalla, backoff 5→30 s y barrido único sin PC hechos ([DeskScreens.kt:125-155](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L125-L155)). **Pendiente:** `search()` sigue descartando el JSON y duplicando `GET /api/state` ([DeskRepo.kt:250, 453-459](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L453-L459), [DeskScreens.kt:372](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L372)); además hay doble SSE con `DeskService` (**M1**). |
| **N9** | **parcial** | [BootReceiver.kt:19-24](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/BootReceiver.kt#L19-L24) re-registra Health Services (sin `goAsync()`, **M5**). **Pendiente:** doble `apply()` en [ShadowRide.kt:57-58](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/ShadowRide.kt#L57-L58) y caducidad 6 h solo al llegar otro fix ([L82-86](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/ShadowRide.kt#L82-L86)). |
| **N10** | **parcial** | Solo se corrigió `waitWifi()` en `post()` ([DeskRepo.kt:328](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L328)). Siguen: JSON crudo cada 60 s sin comparar cambios ([L262-265](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L262-L265)), cero persistencia en `stream()` ([L297-303](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L297-L303)), `delay(200)` ([L201](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L201)) y `disconnect()` fuera de `try/finally` ([L334, L353, L386](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L334-L386)). |
| **N11** | **resuelto** | [DeskScreens.kt:157-159](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L157-L159) exige `if (granted) DeskService.start(ctx)`. |
| **N12** | **resuelto** | [AndroidManifest.xml:104-105](../../phone/wear/src/main/AndroidManifest.xml#L104-L105) fija `UPDATE_PERIOD_SECONDS = 0` en `ClaudeComplication`. |
| **N13** | **sin resolver** | [wear-energia.md:1-97](../../docs/designs/wear-energia.md#L1-L97) sigue sin sección de medición (`M1`) ni inventario completo; sin `Log.d` en `holdWifi`/`releaseWifi`/`refresh*`. |
| **N14** | **sin resolver** | Siguen las recomposiciones completas de `ToolList` ([DeskScreens.kt:113-114](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L113-L114), [PlacesScreens.kt:144, 157-160, 174](../../phone/wear/src/main/java/com/jjas/tools/wear/places/PlacesScreens.kt#L144-L174), [RideScreen.kt:39, 53](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideScreen.kt#L39-L53)) y `BG = 0xFF1E1F22` ([Widgets.kt:74, 126](../../phone/wear/src/main/java/com/jjas/tools/wear/tiles/Widgets.kt#L74-L126)). |
| **N15** | **parcial** | Arreglado [widget_koala.xml:3](../../phone/wear/src/main/res/xml/widget_koala.xml#L3). Quedan comentarios de pasos/red ([AndroidManifest.xml:6, 49](../../phone/wear/src/main/AndroidManifest.xml#L6-L49), [Widgets.kt:245](../../phone/wear/src/main/java/com/jjas/tools/wear/tiles/Widgets.kt#L245)), código/imports muertos ([DeskScreens.kt:8-9, 11, 29, 37, 67, 81-85](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L81-L85)) y `tiles`/`protolayout` en [build.gradle.kts:72-73](../../phone/wear/build.gradle.kts#L72-L73). |
| **N16** | **resuelto** | [MainActivity.kt:90](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L90) usa `nav.navigate(startRoute) { launchSingleTop = true }`. |

---

### 2. Hallazgos nuevos (solo Alta y Media)

#### Severidad Alta

- **A1 (`D2`/`R2`) — `DeskService`: el tope de 6 h queda anulado con SSE y corta/reabre SSE cada 90 s en trabajo silencioso**
  - **Dónde:** [DeskService.kt:83, 94-113, 210](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L94-L113)
  - **Qué pasa:** La lambda de `stream()` ([L98](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L98)) no comprueba `MAX_RUN_MS` y en latidos (`d == null`) no actualiza `lastBusy`; además [L102](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L102) (`else continue`) salta las guardas de [L104-118](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L104-L118). Con un agente pegado en `working == true`, el servicio y el Wi‑Fi corren indefinidamente; con un agente trabajando en silencio > 90 s, desconecta SSE, hace `GET /api/state` y reabre SSE cada ~90 s.
  - **Propuesta:** Comprobar `now - startedAt < MAX_RUN_MS` dentro de la lambda de `stream()` y **antes** de `else continue` (o al inicio del `while`); en latidos (`d == null`), mantener abierto el stream mientras `prev?.working == true || prev?.job?.busy == true`.

- **A2 (`R2`/`R3`/`R4`) — `DeskRepo.stream()`: vigilante `closer` con carrera de arranque, cancelación tragada y doble `disconnect()`**
  - **Dónde:** [DeskRepo.kt:287-319](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L287-L319)
  - **Qué pasa:** `closer` se lanza con `CoroutineStart.DEFAULT` (si se cancela antes de entrar al `try`, el socket queda colgado hasta 4–60 s). Cuando `closer` sí cierra el socket durante `c.responseCode`/`readLine()`, lanza `SocketException`, que [L291](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L291)/[L313-315](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L313-L315) tragan devolviendo `false`/`true` en vez de relanzar `CancellationException`. Al salir normal, [L317-318](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L317-L318) ejecuta `c.disconnect()` sin `runCatching` en paralelo con el `finally` de `closer`.
  - **Propuesta:** Usar un cierre idempotente con `AtomicBoolean` registrado con `coroutineContext.job.invokeOnCompletion { close() }` (en vez de `launch`) y llamar `coroutineContext.ensureActive()` antes de `c.responseCode` y al inicio de `catch (e: Exception)`.

- **A3 (`R2`/`R4`) — `AnswerReceiver` y `DeskRepo.answer()`/`send()`: `withTimeoutOrNull(7_000)` no corta I/O bloqueante (riesgo de ANR) y tráfico sobre Bluetooth si `waitWifi() == null`**
  - **Dónde:** [AnswerReceiver.kt:22-34](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/AnswerReceiver.kt#L22-L34), [DeskRepo.kt:341-362, 370-394](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L341-L394)
  - **Qué pasa:** `answer()` ([L344](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L344)) y `send()` ([L374](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L374)) no abortan si `waitWifi()` es `null` (llaman `open(null, ...)` por Bluetooth). Además, `answer()` no cierra el socket al cancelarse, así que `withTimeoutOrNull(7_000)` espera hasta ~12–16 s antes de llegar a `finally { releaseWifi(); pending.finish() }` (ANR).
  - **Propuesta:** Abortar con `val net = waitWifi() ?: return@withContext ...` en `answer()` y `send()`, envolver `c.disconnect()` en `try/finally`, y cerrar el socket en `invokeOnCompletion` (con `AtomicBoolean`) para que los 7 s corten realmente el I/O.

#### Severidad Media

- **M1 (`R3`/`R2`) — `DeskScreens`: doble SSE con `DeskService`, SSE huérfano al cambiar de PC (`nextPc`), mutación en `Dispatchers.IO` y `fresh` roto en SSE**
  - **Dónde:** [DeskScreens.kt:125-155, 215, 225, 356-360](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L125-L155)
  - **Qué pasa:** Abre un segundo `/events/reloj` si `DeskService` ya está conectado; `WhileVisible(lanOk)` no incluye `DeskRepo.server`, así que `nextPc()` deja el SSE abierto en la PC vieja; [L145-149](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L145-L149) muta estado Compose desde `Dispatchers.IO`; y al ignorar latidos (`e == null`), `fresh` ([L215](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L215)) caduca a los 30 s si se actualiza `now`, pudiendo ocultar los botones de permiso ([L225](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L225)).
  - **Propuesta:** Cambiar a `WhileVisible(lanOk, DeskRepo.server)`, mover mutaciones a `Dispatchers.Main`, reutilizar un único stream cuando `DeskService` ya esté conectado en SSE y mantener `fresh` activo mientras el stream siga vivo.

- **M2 (`R2`) — `DeskRepo`: carrera de `NetworkCallback` tras `releaseWifi()` y doble decremento en `.onFailure`**
  - **Dónde:** [DeskRepo.kt:60-62, 160-204](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L160-L204)
  - **Qué pasa:** `onAvailable`/`onLost` ([L166-167](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L166-L167)) corren sin sincronizar ni comprobar `wifiCb === this`: un `onAvailable` rezagado tras `releaseWifi()` deja `wifi != null` con `holders == 0`, y `waitWifi()` ([L193](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L193)) devuelve una red muerta. Además, decrementar `holders` en `.onFailure` ([L177](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L177)) provoca doble decremento cuando el llamador ejecuta su `releaseWifi()`.
  - **Propuesta:** Sincronizar `onAvailable`/`onLost` sobre `DeskRepo` comprobando `if (wifiCb === this)`, y dejar el decremento solo al `releaseWifi()` emparejado (o devolver `Boolean` en `holdWifi()`).

- **M3 (`D2`/`R2`) — `DeskService`: servicio zombi sin bucle si se reactiva rápido antes de `onDestroy()`**
  - **Dónde:** [DeskService.kt:34, 46-52, 135](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L46-L52)
  - **Qué pasa:** Al salir `loop()` con `stopSelf()` ([L135](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L135)), no se reinicia `started` ni se suelta Wi‑Fi. Si el usuario reactiva «Avisarme» antes de `onDestroy()`, `L46` omite relanzar `loop()` y deja el servicio y el Wi‑Fi vivos sin corrutina.
  - **Propuesta:** Sustituir `started` por `loopJob: Job?` (lanzar si `loopJob?.isActive != true`) y envolver `loop()` en `try { ... } finally { dropWifi() }`.

- **M4 (`D2`/`S1`) — `RideService`: `onDestroy()` no reinicia `Ride.live`, carrera en `ExerciseUpdateCallback` y `onRegistrationFailed` mudo**
  - **Dónde:** [RideService.kt:64, 72, 84, 129-134, 171-173, 198-206](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideService.kt#L198-L206)
  - **Qué pasa:** Si el sistema destruye el servicio en marcha, `onDestroy()` deja `Ride.live.active == true`: `RideScreen` mantiene el bucle cada 10 s y un nuevo inicio omite `start()`/`startForeground()` en [L72](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideService.kt#L72) (crash FGS). Además, `setUpdateCallback(callback)` ([L84](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideService.kt#L84)) sin executor principal compite sobre `ended`/`Ride.live`, `onRegistrationFailed` no detiene el ejercicio y `stop()` espera 10 s aunque `endExerciseAsync()` falle.
  - **Propuesta:** En `onDestroy()` añadir `ended = true; Ride.live = Ride.Live()`; pasar `ContextCompat.getMainExecutor(this)` a `setUpdateCallback`; llamar `scope.launch { stop() }` en `onRegistrationFailed` y `finish(); return` inmediato si falla `endExerciseAsync()`.

- **M5 (`D2`) — `BootReceiver`: re-registro asíncrono de Health Services sin `goAsync()` y falso `sleepSupported = false`**
  - **Dónde:** [BootReceiver.kt:14-26](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/BootReceiver.kt#L14-L26), [ActivityRepo.kt:112-133](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/ActivityRepo.kt#L112-L133)
  - **Qué pasa:** `ActivityRepo.register(ctx)` encadena dos `ListenableFuture` asíncronos, pero `BootReceiver.onReceive()` retorna sin `goAsync()`, permitiendo que Android congele/mate el proceso antes de registrar el listener pasivo; además, si `getCapabilitiesAsync()` falla en el boot (`c == null`), [ActivityRepo.kt:118-120](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/ActivityRepo.kt#L118-L120) guarda `sleepSupported = false`.
  - **Propuesta:** Usar `val pending = goAsync()` en `BootReceiver` cerrándolo vía callback `onDone` en `ActivityRepo.register()` (con tope ~8 s), y retornar temprano en `ActivityRepo.kt:117` si `c == null`.

- **M6 (`IRS`) — Desfases en `wear-energia.md` v3 respecto al código**
  - **Dónde:** [wear-energia.md:50-53, 59-60](../../docs/designs/wear-energia.md#L50-L60) vs. [AnswerReceiver.kt:24-33](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/AnswerReceiver.kt#L24-L33), [DeskService.kt:130-132, 209](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L209)
  - **Qué pasa:** [L59-60](../../docs/designs/wear-energia.md#L59-L60) aún dice que en `AnswerReceiver` el Wi‑Fi lo tiene «Avisarme» (contradice `L44-45` y `AnswerReceiver.kt:24, 31`), y [L50-51](../../docs/designs/wear-energia.md#L50-L51) dice reintento de SSE en **10 min** para servidor viejo, mientras `LIVE_RETRY_MS` es **2 min** para todo.
  - **Propuesta:** Alinear [wear-energia.md:50-60](../../docs/designs/wear-energia.md#L50-L60) con el código (o separar 10 min cuando `!connected`).

---

### 3. Veredicto

**Casi, pero todavía NO está lista en batería:** los drenajes grandes en reposo ya quedaron resueltos, pero faltan cerrar los **3 bugs de severidad Alta** del nuevo código de red (`A1` tope de 6 h anulado en SSE, `A2` cancelación/cierre del socket en `stream()`, y `A3` timeout/Bluetooth en `AnswerReceiver`/`answer`/`send`) antes de darla por cerrada.
