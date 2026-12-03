# Auditoría de batería (Gemini + EGM), 2026-12-02

## Estado de los arreglos
- **Tanda 1 (hecha 2026-12-02):** #1 y #2 (pantallas solo trabajan visibles: `ui/Visible.kt`), #4 (GPS y brújula
  con `LifecycleResumeEffect`, brújula apagada al llegar), #6 (barridos solo desde una pantalla visible, cada
  2 min, primero las otras PCs), #7 (animación y reloj de Rodada solo visibles; Rodada cada 10 s), #8 (bug de
  `DeskService`, widget sin red, `waitWifi` no espera si nadie pidió Wi‑Fi), #10 y #11 (guardar/redibujar solo si
  cambió; estado de la PC a disco cada 60 s; notificaciones solo si cambia el texto). Verificado: con la pantalla
  apagada la app suelta el Wi‑Fi y no consulta la PC.
- **Tanda 2 (hecha 2026-12-02):** #5 (Rodada termina sola tras 30 min sin moverse o 6 h; limpia el callback;
  `ShadowRide` caduca a las 6 h, entrega en lotes de 30 s y se olvida tras reiniciar), «Avisarme» suelta el Wi‑Fi en
  pausas ≥ 60 s y pasa a modo sin conexión tras 3 fallos (antes 4), #9 (alarma de pasos cada hora y sin despertar;
  lectura del sensor máx. 3 s), #12 (complicaciones: Bici solo por empuje, Claude y Koala cada hora), #13 (lista de
  Lugares con GPS balanceado cada 10 s / 10 m; flecha con alta precisión y 2 m), #14 (abrir desde una notificación
  navega sin reconstruir la app).
- **#9 resuelto quitando los pasos:** el Koala ya no cuenta pasos (sin sensor ni alarmas); Health Services solo
  entrega el estado de actividad.
- **Tanda 3 (hecha 2026-12-02):** #3. monitor_cel tiene `/events/reloj` (SSE ligero: ~0.5 KB, solo cambios,
  latido 25 s). «Avisarme» lo usa mientras un agente trabaja (hasta 90 s después) en lugar de consultar cada
  3–10 s; si el servidor no lo tiene, vuelve a consultar y reintenta en 10 min. Medido: un permiso llegó al reloj
  en 0.75 s y sin conexiones repetidas.

Revisores: auditor_bateria (docs/reviewers) y egm-codebase-details, con `agy` en modo solo lectura sobre
[docs/designs/wear-energia.md](../designs/wear-energia.md) y el código de `phone/wear`. Hallazgos verificados
por Claude: #6, #8 y #10 confirmados en el código.

# Informe consolidado de auditoría — `docs/designs/wear-energia.md` vs. `phone/wear`

- **Documento auditado:** [wear-energia.md](../../docs/designs/wear-energia.md#L1-L90) (líneas 1–90)
- **Revisores Goldfish ejecutados:**
  - `auditor_bateria` ([auditor_bateria.md](../../docs/reviewers/auditor_bateria.md) / estándar [bateria-wear.md](../../docs/standards/bateria-wear.md)) — **completado** (en reintento de solo lectura)
  - `egm-codebase-details` ([codebase_details.md](https://github.com/google/elephant-goldfish-model/blob/main/agents/codebase_details.md) / estándar [implementation-readiness-standard.md](https://github.com/google/elephant-goldfish-model/blob/main/resources/document_standards/implementation-readiness-standard.md)) — **completado**
- **Modo:** Solo auditoría (no se modificó ni creó ningún archivo).

---

## Severidad Alta

### 1. Wi-Fi retenido continuamente en `DeskService` y en pantallas Compose con la pantalla apagada
- **ID de regla:** `R2` (y discrepancia doc/código)
- **Archivo:línea:** [DeskService.kt:47, 149](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L47-L149), [DeskScreens.kt:82-85](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L82-L85), [KoalaScreen.kt:97-100](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/KoalaScreen.kt#L97-L100), [DeskRepo.kt:159-182](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L159-L182) vs. [wear-energia.md:31-35, 59-60](../../docs/designs/wear-energia.md#L31-L60)
- **Qué pasa:** `DeskService` llama `DeskRepo.holdWifi()` en `onStartCommand` y solo libera en `onDestroy()`, reteniendo la `NetworkCallback` de `TRANSPORT_WIFI` hasta 2 h seguidas incluso durante pausas de 60 s en reposo o 3 min sin conexión. En `AgentsScreen` y `KoalaScreen`, `holdWifi()`/`releaseWifi()` están en `DisposableEffect(Unit)`, que no se ejecuta al apagarse la pantalla (`ON_STOP`); además `KoalaScreen` pide Wi-Fi incluso sin permiso LAN, y en `DeskRepo.kt:160, 168-172` `holders++` queda desbalanceado si `requestNetwork` falla (sin sincronización `@Volatile`).
- **Costo estimado:** Mantiene encendido el radio Wi-Fi continuamente (~30–80 mA) impidiendo volver a Bluetooth hasta 2 h en `DeskService` o indefinidamente si se baja la muñeca en `AgentsScreen`/`KoalaScreen`.
- **Propuesta:** Cambiar `DisposableEffect` por `LifecycleResumeEffect` (`ON_RESUME`/`ON_PAUSE`) en `AgentsScreen` y `KoalaScreen` (condicionado a `hasLanPermission`). En `DeskService`, liberar Wi-Fi entre lecturas cuando el intervalo sea ≥ 60 s o en modo offline (`try/finally { releaseWifi() }`). Corregir el desbalanceo de `holders` en `onFailure` de `requestNetwork`.
- **Cómo verificarlo:** Apagar la pantalla con `AgentsScreen`/`KoalaScreen` abiertas y con `DeskService` en reposo; ejecutar `adb shell dumpsys connectivity | grep -iE "TRANSPORT_WIFI|jjas"` (0 `NetworkRequest` retenidos) y comparar `Wifi running` en `adb shell dumpsys batterystats --charged com.jjas.tools.phone`.

### 2. Sondeo HTTP corto (< 30 s) activo con la pantalla apagada
- **ID de regla:** `R1` (y discrepancia doc/código)
- **Archivo:línea:** [DeskService.kt:60-100](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L60-L100), [DeskScreens.kt:89-102](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L89-L102), [KoalaScreen.kt:101-108](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/KoalaScreen.kt#L101-L108) vs. [wear-energia.md:31-42, 58-60, 85](../../docs/designs/wear-energia.md#L31-L85)
- **Qué pasa:** En `DeskService.kt:90-99`, con la pantalla apagada se sondea cada 3 s (Claude+token), 5 s (`job.busy`) y 10 s (`working`); los ciclos de 5 s y 10 s son < 30 s sin justificación escrita ni tope de duración absoluta si `working` queda en `true`. Además, `AgentsScreen` (2.5 s / 5 s) y `KoalaScreen` (15 s) usan `LaunchedEffect`, por lo que siguen sondeando HTTP con la pantalla apagada.
- **Costo estimado:** Despierta CPU y radio Wi-Fi entre 4 y 24 veces por minuto con la pantalla apagada, bloqueando el paso del radio a bajo consumo.
- **Propuesta:** Envolver los bucles de `AgentsScreen` y `KoalaScreen` en `repeatOnLifecycle(Lifecycle.State.RESUMED)`. En `DeskService`, elevar el sondeo a ≥ 30 s cuando no haya permiso pendiente/token (o migrar a SSE, ver `R3`) y agregar un tope máximo total (p. ej. 4–6 h) independiente de `IDLE_STOP_MS`.
- **Cómo verificarlo:** `adb shell dumpsys batterystats --reset`, abrir `AgentsScreen`/`KoalaScreen` y apagar pantalla 10 min; confirmar 0 peticiones en `adb logcat -s Desk` y comparar wakeups/paquetes en `adb shell dumpsys batterystats com.jjas.tools.phone`.

### 3. Sondeo periódico a `/api/state` existiendo canal SSE `/events` en el servidor
- **ID de regla:** `R3`
- **Archivo:línea:** [DeskRepo.kt:219](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L219), [DeskService.kt:60-99](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L60-L99), [DeskScreens.kt:92-101](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L92-L101), [KoalaScreen.kt:103-107](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/KoalaScreen.kt#L103-L107), [wear-energia.md:14-15, 84](../../docs/designs/wear-energia.md#L14-L84)
- **Qué pasa:** El documento confirma que el servidor `monitor_cel` expone SSE (`/events`), pero el reloj no lo consume y realiza `GET /api/state` (~15 KB) cada 2.5–15 s para detectar cambios de estado, permisos y trabajos de voz. *(Formato exacto y keepalive de `/events` en el servidor: **sin verificar**, servidor fuera de alcance).*
- **Costo estimado:** Con Claude trabajando, 20–24 peticiones HTTP completas/min (~300–360 KB/min + parseo JSON) incluso sin cambios de estado.
- **Propuesta:** Consumir `/events` (SSE) mientras `DeskService` vigila agentes activos o `AgentsScreen` está en `RESUMED`, con reconexión con backoff exponencial y usando `GET /api/state` solo al conectar o como respaldo si SSE cae.
- **Cómo verificarlo:** Medir `Wifi Rx/Tx bytes` y `Rx/Tx packets` con `adb shell dumpsys batterystats com.jjas.tools.phone` durante 15 min de trabajo activo de Claude antes y después de usar `/events`.

### 4. GPS de alta precisión (`2 s`) y brújula (`TYPE_ROTATION_VECTOR`) permanecen activos con la pantalla apagada
- **ID de regla:** `S2` / `S1` (y discrepancia doc/código)
- **Archivo:línea:** [PlacesRepo.kt:73-90, 97-125](../../phone/wear/src/main/java/com/jjas/tools/wear/places/PlacesRepo.kt#L73-L125), [PlacesScreens.kt:88, 139-140, 169-172](../../phone/wear/src/main/java/com/jjas/tools/wear/places/PlacesScreens.kt#L88-L172) vs. [wear-energia.md:74-75](../../docs/designs/wear-energia.md#L74-L75)
- **Qué pasa:** `rememberLocation()` (`PRIORITY_HIGH_ACCURACY`, 2 s) y `rememberHeading()` (`TYPE_ROTATION_VECTOR`, `SENSOR_DELAY_UI`) usan `DisposableEffect`, no un efecto de ciclo de vida. Al apagarse la pantalla (`ON_STOP`), el GPS de alta precisión y la fusión de sensores 9-DoF siguen activos en segundo plano sin una rodada en curso (contradiciendo «Se quitan al cerrar»). Además, `PlaceGoScreen` mantiene registrada la brújula incluso cuando `arrived == true` y solo muestra un ícono estático `Check`.
- **Costo estimado:** GPS de alta precisión + acelerómetro/giroscopio/magnetómetro (~16 Hz) continuos con la pantalla apagada mientras la `Activity` siga en memoria (~100–150 mA).
- **Propuesta:** Usar `LifecycleResumeEffect` en `rememberLocation()` y `rememberHeading()` para detener ubicación y sensores en `ON_PAUSE` y reactivarlos en `ON_RESUME`, y desactivar `rememberHeading` cuando `arrived == true`.
- **Cómo verificarlo:** Abrir `PlaceGoScreen`, apagar la pantalla (`adb shell input keyevent KEYCODE_SLEEP`) y comprobar 0 clientes/listeners activos en `adb shell dumpsys location | grep -A5 -i jjas` y `adb shell dumpsys sensorservice | grep -i jjas`.

### 5. `RideService` y `ShadowRide` carecen de límite máximo o parada por inactividad, y `RideService` no limpia callback en fallo/destrucción
- **ID de regla:** `D2` / `S1`
- **Archivo:línea:** [RideService.kt:76-118, 166-169](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideService.kt#L76-L169), [ShadowRide.kt:45-69](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/ShadowRide.kt#L45-L69), [wear-energia.md:63-69](../../docs/designs/wear-energia.md#L63-L69)
- **Qué pasa:** `RideService` inicia un ejercicio `BIKING` con `setIsGpsEnabled(true)` y `setIsAutoPauseAndResumeEnabled(false)` sin límite de tiempo ni detección de inactividad: si el usuario olvida pulsar «Terminar», corre indefinidamente. Además, `onFailure` (`L96-100`) y `onDestroy()` (`L166-169`) no llaman `clearUpdateCallbackAsync(callback)` ni `endExerciseAsync()`. En `ShadowRide`, si nunca llega el fin de ejercicio desde Health Services (crash o reinicio), el `PendingIntent` de ubicación pasiva permanece registrado indefinidamente (tampoco se limpia en `BOOT_COMPLETED`).
- **Costo estimado:** En `RideService`, GPS activo indefinido (~100–150 mA, agota el reloj en 3–5 h); en `ShadowRide`, despertares indefinidos de `ShadowReceiver` y escrituras a disco ante cualquier fix pasivo del sistema.
- **Propuesta:** Añadir a `RideService` parada automática tras 20–30 min sin aumento de distancia/velocidad y tope duro de 6 h (llamando `finish()`), limpiando `clearUpdateCallbackAsync` en `onFailure` y `onDestroy`. En `ShadowRide`, guardar `startTs`, caducar automáticamente tras > 4–6 h o > 30 min sin movimiento en `onFixes()`, y limpiar estado al recibir `BOOT_COMPLETED`.
- **Cómo verificarlo:** Iniciar una rodada sin movimiento y confirmar cierre automático en `adb logcat -s Ride`, `adb shell dumpsys activity services com.jjas.tools.phone` y `adb shell dumpsys location`.

### 6. Tormenta de barridos `/24` sin límite cuando `server` está vacío y barridos automáticos cada 2–3 min en segundo plano
- **ID de regla:** `R5` / `R4` (y discrepancia doc/código)
- **Archivo:línea:** [DeskRepo.kt:217-240, 354-392](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L217-L392), [DeskScreens.kt:91-101](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L91-L101), [DeskService.kt:96, 174](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L96-L174) vs. [wear-energia.md:26-28, 41](../../docs/designs/wear-energia.md#L26-L41)
- **Qué pasa:**
  1. En `DeskRepo.kt:217`, cuando `server` está vacío llama `search()` **sin comprobar ni actualizar `lastSearch`** (y `search()` nunca actualiza `lastSearch`): en `AgentsScreen`, se llama `search()` en L91 e inmediatamente otra vez en L93, repitiendo 253 sockets TCP cada 5 s indefinidamente (`KoalaScreen` cada 15 s).
  2. Con `server` configurado, `fetch()` (`L224-226`) dispara barridos `/24` automáticos cada 2 min sin que el usuario lo pida. Como `DeskService` entra en `OFFLINE_EVERY_MS` (3 min) tras **4 fallos** (`fails > 3` en `L96`, contradiciendo «tras 3 fallos» del doc), cada sondeo offline dispara un barrido completo durante 2 h (~40 barridos).
  3. Además, `fetch()` barre la `/24` **antes** de probar las otras PCs guardadas (`L231-239`), y descarta el JSON ya leído por `search()` (`L382`) para volver a pedir `/api/state` (`L226`). *(Nota exacta: son 253 IPs, `(1..254).filter { it != self }`, no 254).*
- **Costo estimado:** Ráfagas de ~6 s de Wi-Fi/CPU (64 coroutines / 253 sockets TCP) cada 5 s sin `server` o cada 3 min (~10,000 intentos TCP en 2 h de `DeskService` fuera de casa).
- **Propuesta:** Probar primero las otras PCs guardadas; limitar `search()` al botón manual «Buscar la PC» (o máx. 1 vez por cambio de red, nunca en fondo ni desde el widget), actualizando `lastSearch` dentro de `search()` y reutilizando el `body` ya leído; eliminar la llamada duplicada `search()` en `DeskScreens.kt:91`; usar backoff exponencial en fallos (`DeskService` y pantallas) y auto-stop tras ~15–20 min offline; corregir `fails >= 3` (o el doc).
- **Cómo verificarlo:** Con la PC apagada (y con `server` vacío), observar `adb logcat -s Desk | grep "search:"` durante 15 min: debe registrar 0 barridos automáticos y tiempos crecientes entre reintentos.

### 7. Bucles `while(true)` de UI (`KoalaScreen` cada 750 ms y `RideScreen` cada 1 s) siguen corriendo con la pantalla apagada
- **ID de regla:** `U1` (y componente omitido en el doc)
- **Archivo:línea:** [KoalaScreen.kt:87-95, 118-121](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/KoalaScreen.kt#L87-L121), [RideScreen.kt:38-39](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideScreen.kt#L38-L39) vs. [wear-energia.md:58, 62-65](../../docs/designs/wear-energia.md#L58-L65)
- **Qué pasa:** `KoalaScreen` ejecuta `while (true) { delay(750); frame = 1 - frame }` (incluso en `Pose.SAD`, que solo tiene un drawable estático) y un bucle de recarga cada 30 s en `LaunchedEffect(Unit)`, sin pausarse al apagar la pantalla o en modo ambiente. `RideScreen` (omitido en `wear-energia.md`) corre `while (true) { now = System.currentTimeMillis(); delay(1000) }` cada 1 s incluso sin rodada activa y con la pantalla apagada, para un contador que solo muestra minutos (`fmtDur`).
- **Costo estimado:** Despierta CPU y el hilo principal de Compose 1–1.3 veces/s continuamente mientras la pantalla está apagada.
- **Propuesta:** Envolver los bucles en `repeatOnLifecycle(Lifecycle.State.RESUMED)`; en `KoalaScreen`, omitir la animación si `m.pose == Pose.SAD`; en `RideScreen`, ejecutar el tick solo si `Ride.live.active` es `true` y con `delay(15_000)` o `delay(30_000)`.
- **Cómo verificarlo:** Abrir `KoalaScreen` y `RideScreen`, apagar la pantalla 5 min y verificar 0 frames/recomposiciones nuevas con `adb shell dumpsys gfxinfo com.jjas.tools.phone` y menor CPU en `adb shell dumpsys batterystats com.jjas.tools.phone`.

### 8. `AgentsWidget` bloquea 6 s en red sin pedir Wi-Fi (`waitWifi` busy-wait cada 200 ms) y bug en `DeskService` impide refrescar por permisos (pero duplica fetches al cambiar agente)
- **ID de regla:** `W2` / `W1` / `R4` (y contradicción directa doc/código + bug funcional)
- **Archivo:línea:** [Widgets.kt:107-111, 242-272](../../phone/wear/src/main/java/com/jjas/tools/wear/tiles/Widgets.kt#L107-L272), [DeskRepo.kt:185-195, 218](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L185-L218), [DeskService.kt:67, 74-76](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L67-L76), [AnswerReceiver.kt:21-28](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/AnswerReceiver.kt#L21-L28) vs. [wear-energia.md:43-44, 78-79](../../docs/designs/wear-energia.md#L43-L79)
- **Qué pasa:**
  1. `AgentsWidget.provideWidgetData()` llama `withTimeoutOrNull(6_000) { DeskRepo.fetch() }` sin haber llamado `holdWifi()`. Estando en Bluetooth, `DeskRepo.waitWifi()` (`L192`) hace un bucle `while (wifi == null) delay(200)` quemando los 6 s completos (30 despertares inútiles); si hay Wi-Fi sin PC, el widget puede disparar un barrido `/24`.
  2. En `DeskService.kt:67`, `prev = cur` se ejecuta **antes** del `if` de `L74` (`prev == null || ... || cur.permission != prev.permission`), dejando ambas condiciones siempre en `false`: la llegada de un permiso nunca dispara `refreshAgents()` (contradice `wear-energia.md:43-44`). En cambio, cuando cambia `who`/`needs`, `refreshAgents()` invoca `AgentsWidget`, que ejecuta un **segundo `GET /api/state` redundante** milisegundos después del de `DeskService`.
  3. El mismo `waitWifi()` de 8 s + timeout HTTP de 4 s afecta a `AnswerReceiver` (omitido en el doc), pudiendo superar el límite ANR de ~10 s de `goAsync()`.
- **Costo estimado:** 6 s de bloqueo y 30 despertares CPU en cada dibujo de `AgentsWidget` sobre Bluetooth; doble tráfico HTTP/escritura flash en transiciones de agente; riesgo de ANR en `AnswerReceiver`.
- **Propuesta:** Leer solo caché (`DeskRepo.desk`) en `AgentsWidget.provideWidgetData()` (0 red en el widget). En `DeskRepo.waitWifi()`, retornar `null` inmediatamente si `holders == 0` y la red activa no es Wi-Fi (y reemplazar `delay(200)` por `CompletableDeferred`). En `DeskService.kt`, mover `prev = cur` después de la línea 76. En `AnswerReceiver`, adquirir `holdWifi()` con `try/finally { releaseWifi() }` y timeout acotado (< 7 s).
- **Cómo verificarlo:** Con el reloj en Bluetooth y `DeskService` apagado, refrescar `AgentsWidget` y confirmar en `adb logcat -s Desk` que no hay `wifi: not available` ni `GET /api/state` desde el widget (< 50 ms). Agregar test JUnit para la condición `shouldRefreshAgents(prev, cur)` con cambios de `permission`.

---

## Severidad Media

### 9. Alarma `ELAPSED_REALTIME_WAKEUP` cada 15 min las 24 h + riesgo de ANR en `StepAlarm.goAsync()`
- **ID de regla:** `D1`
- **Archivo:línea:** [StepCounter.kt:46, 85-105](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/StepCounter.kt#L46-L105), [wear-energia.md:51-55, 86](../../docs/designs/wear-energia.md#L51-L86)
- **Qué pasa:** `StepCounter.schedule()` registra `setInexactRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP, 15 min, 15 min)` de forma permanente solo para acercar el corte de medianoche, despertando la CPU ~96 veces/día (incluida toda la noche). Además, `StepAlarm.onReceive()` usa `goAsync()` esperando `readCounter()` con `withTimeoutOrNull(10_000)`, rozando el límite ANR de Android si el reloj está quieto o cargando.
- **Costo estimado:** ~96 despertares de SoC/día (cada uno abriendo `TYPE_STEP_COUNTER` hasta 10 s y disparando hoy escrituras/redibujos por el hallazgo #10).
- **Propuesta:** Cambiar a `AlarmManager.ELAPSED_REALTIME` (sin `_WAKEUP`) o ampliar a `INTERVAL_HOUR`, más una única alarma diaria inexacta cerca de las 23:55 para el corte de medianoche; reducir el timeout de `readCounter()` en segundo plano a 2–3 s.
- **Cómo verificarlo:** `adb shell dumpsys alarm | grep -A3 -i StepAlarm` (verificar ausencia de `ELAPSED_REALTIME_WAKEUP` cada 15 min) y comparar `Wakeup alarms` en `adb shell dumpsys batterystats --charged com.jjas.tools.phone`.

### 10. Escrituras en `SharedPreferences`, refrescos de widgets/complicaciones y notificaciones repetidas cuando nada cambió
- **ID de regla:** `W1` / `A1`
- **Archivo:línea:** [ActivityRepo.kt:70-80, 93-101, 129-130, 162](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/ActivityRepo.kt#L70-L162), [StepCounter.kt:67-69](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/StepCounter.kt#L67-L69), [BattRepo.kt:34-38, 46-48](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BattRepo.kt#L34-L48), [ShadowRide.kt:71-76](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/ShadowRide.kt#L71-L76), [DeskService.kt:80, 83, 104-112](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L80-L112), [RideService.kt:131, 148-152](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideService.kt#L131-L152)
- **Qué pasa:**
  - `ActivityRepo.onSteps()` (`L95`) valida `steps < day.steps` en vez de `<=`: con 0 pasos nuevos, cada alarma de 15 min (y cada 30 s en `KoalaScreen`) escribe `"steps"` y `"activity"` prefs y llama `refreshKoala()` (widget con `BitmapFactory.decodeResource` + complicación). Lo mismo ocurre en `onActivityState()`, `register()` y `onDistance()`.
  - `BattRepo.logRide()` llama `updateBike()` (escribe prefs + refresca 2 widgets y 2 complicaciones) *antes* de comprobar `if (bike === before) return`.
  - `ShadowRide.onFixes()` escribe prefs aunque `addFix()` haya descartado todos los puntos.
  - `DeskService.updateOngoing()` llama `NotificationManager.notify()` cada 3 s y `RideService.updateNotif()` en cada `ExerciseUpdate` aunque el texto no cambie.
- **Costo estimado:** Decenas a cientos de escrituras flash (`apply()`), IPCs a SystemUI (hasta 20/min en `DeskService`) y ~96 redibujos de widgets/complicaciones redundantes al día.
- **Propuesta:** Comprobar igualdad antes de guardar/refrescar (`if (d == day) return` en `ActivityRepo.save`, `steps <= day.steps` en `onSteps`, `if (next == bike) return` en `BattRepo.updateBike`, `if (t == prev) return` en `StepCounter` y `ShadowRide`) y llamar `refreshKoala()` solo si cambió el estado visible de `koalaNow()`. Cachear `lastNotifText` en `DeskService` y `RideService` (y throttle ≥ 3–5 s en `RideService`).
- **Cómo verificarlo:** Contar invocaciones de `save()`, `refresh*()` y `notify()` en `adb logcat` durante 30 min con el reloj quieto (deben bajar a 0 cuando los valores sean idénticos) y cubrir la idempotencia con tests JUnit.

### 11. Persistencia del JSON completo (~15 KB) en `SharedPreferences` en cada lectura HTTP
- **ID de regla:** `A2` / `A1`
- **Archivo:línea:** [DeskRepo.kt:219, 246, 250](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L219-L250), [KoalaScreen.kt:103-107](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/KoalaScreen.kt#L103-L107)
- **Qué pasa:** Cada `DeskRepo.fetch()` exitoso guarda el `body` crudo completo (~15 KB) con `prefs.edit().putString("last", body).putLong("lastTs", now).apply()`, aunque `Desk` solo usa ~20 campos escalares (`KoalaScreen` solo 5 campos de `CodeInput`).
- **Costo estimado:** Hasta 1,200–1,440 escrituras completas de ~15 KB a flash por hora (~18–21 MB/h) durante sesiones con Claude, más presión de GC.
- **Propuesta:** Persistir solo un JSON mínimo con los campos usados por `Desk` (~300–400 B) y escribir a `SharedPreferences` únicamente cuando cambie algún campo (o con throttle ≥ 60 s para `lastTs`).
- **Cómo verificarlo:** Inspeccionar tamaño y timestamp de modificación con `adb shell run-as com.jjas.tools.phone ls -l shared_prefs/desk.xml` durante 5 min de `DeskService` activo.

### 12. Despertares periódicos redundantes en complicaciones y bucles desalineados en `KoalaScreen`
- **ID de regla:** `D4` / `W3`
- **Archivo:línea:** [AndroidManifest.xml:104-105, 120-121, 136-137](../../phone/wear/src/main/AndroidManifest.xml#L104-L137), [Complications.kt:70-109](../../phone/wear/src/main/java/com/jjas/tools/wear/tiles/Complications.kt#L70-L109), [DeskRepo.kt:79](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L79), [KoalaScreen.kt:87-108](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/KoalaScreen.kt#L87-L108)
- **Qué pasa:** `ClaudeComplication` despierta cada 10 min (`600 s`) pero lee solo `DeskRepo.desk` (parseado con el `lastTs` guardado, devolviendo siempre el mismo valor sin red: 144 despertares/día sin cambio). `BikeComplication` despierta cada 1 h (`3600 s`) aunque solo cambia al empujar `refreshBike()`. `KoalaComplication` despierta cada 30 min (`1800 s`) desalineado de `StepAlarm` (15 min). En `KoalaScreen`, dos `LaunchedEffect` independientes corren cada 30 s y cada 15 s por separado.
- **Costo estimado:** ~168+ despertares periódicos diarios redundantes de proveedores de complicaciones y timers desalineados en `KoalaScreen`.
- **Propuesta:** Usar `UPDATE_PERIOD_SECONDS = 0` (solo empuje) en `BikeComplication` y `ClaudeComplication` (o, si se recalcula caducidad de cuota con `System.currentTimeMillis()`, espaciar a ≥ 1800–3600 s). Unificar los dos bucles periódicos de `KoalaScreen` en uno solo.
- **Cómo verificarlo:** Revisar arranques de `ClaudeComplication`, `BikeComplication` y `KoalaComplication` en `adb shell dumpsys batterystats --charged com.jjas.tools.phone` (sección `Services`) tras 24 h.

### 13. Doble cliente GPS simultáneo (`PlacesScreen` → `PlaceGoScreen`), frecuencia excesiva en `PlacesScreen` y falta de lote en `ShadowRide`
- **ID de regla:** `S3` / `S2` (y detalle omitido en el doc)
- **Archivo:línea:** [MainActivity.kt:108-111](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L108-L111), [PlacesScreens.kt:88, 139](../../phone/wear/src/main/java/com/jjas/tools/wear/places/PlacesScreens.kt#L88-L139), [PlacesRepo.kt:73-90](../../phone/wear/src/main/java/com/jjas/tools/wear/places/PlacesRepo.kt#L73-L90), [ShadowRide.kt:53-55](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/ShadowRide.kt#L53-L55) vs. [wear-energia.md:67, 74](../../docs/designs/wear-energia.md#L67-L74)
- **Qué pasa:** Al navegar de `PlacesScreen` a `PlaceGoScreen`, la primera queda viva en el back stack de `SwipeDismissableNavHost`, manteniendo **dos `LocationCallback` simultáneos** de `PRIORITY_HIGH_ACCURACY` cada 2 s sin `setMinUpdateDistanceMeters` (además, `PlacesScreen` solo muestra distancias redondeadas). En `ShadowRide.kt:54`, `.setMinUpdateIntervalMillis(2_000)` (no documentado en `wear-energia.md:67`) sin `.setMaxUpdateDelayMillis(...)` despierta `ShadowReceiver` hasta cada 2 s.
- **Costo estimado:** Doble suscripción Fused Location activa en navegación; GPS de alta precisión en pantalla de lista estática; hasta ~1,800 entregas/h de `BroadcastReceiver` en una rodada de Samsung Health.
- **Propuesta:** Vincular `rememberLocation` al `LocalLifecycleOwner` de cada entrada de navegación (`RESUMED`) para desactivar `PlacesScreen` al abrir `PlaceGoScreen`; parametrizar `intervalMs` y `minDistanceM` (p. ej. `PRIORITY_BALANCED_POWER_ACCURACY`, 5–10 s y 5 m en `PlacesScreen`; 3–5 s y 2 m en `PlaceGoScreen`). En `ShadowRide`, añadir `.setMaxUpdateDelayMillis(30_000)` para entregar fixes pasivos en lote.
- **Cómo verificarlo:** Abrir `PlaceGoScreen` y ejecutar `adb shell dumpsys location | grep -A5 -i jjas` (debe figurar 1 solo request activo, y 0 al apagar la pantalla); verificar `maxUpdateDelayMillis` y conteo de lotes en `adb logcat -s Ride`.

### 14. `MainActivity.onNewIntent` recrea toda la UI Compose al abrir desde notificaciones/widgets/complicaciones
- **ID de regla:** `U2` / `R2` (omisión de implementación)
- **Archivo:línea:** [MainActivity.kt:58-67](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L58-L67)
- **Qué pasa:** `onNewIntent()` vuelve a invocar `setContent { WearApp(startRoute) }`, destruyendo y recreando todo el árbol Compose, `NavController`, `holdWifi()`/`releaseWifi()` y re-registrando Health Services cada vez que el usuario toca una notificación, widget o complicación con la app ya en memoria.
- **Costo estimado:** Picos evitables de CPU, re-registro de `PassiveService` (`flush`) y reconexión de red al cambiar de ruta desde notificaciones/widgets.
- **Propuesta:** Convertir `startRoute` en `mutableStateOf<String?>(null)` y eliminar el `setContent` redundante en `onNewIntent()`.
- **Cómo verificarlo:** Con la app abierta, tocar un widget o notificación y verificar en `adb logcat -s Desk KoalaActivity` que no se repiten `ActivityRepo.register()` ni ciclos innecesarios de `holdWifi`/`releaseWifi`.

### 15. Ausencia de plan de medición/verificación, omisiones del inventario y decisiones abiertas frente a *Implementation Readiness*
- **ID de regla:** `M1` / `IRS` (`implementation-readiness-standard.md`)
- **Archivo:línea:** [wear-energia.md:1-90](../../docs/designs/wear-energia.md#L1-L90), [DeskRepo.kt:203-204, 233, 300-348](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L203-L348), [AndroidManifest.xml:15-25](../../phone/wear/src/main/AndroidManifest.xml#L15-L25)
- **Qué pasa:**
  1. `wear-energia.md` carece de métricas base y comandos de verificación (`M1`), y no hay `Log.d` en `holdWifi`/`releaseWifi` ni en `refreshWidgets`/`refreshComplication` para auditar retención de Wi-Fi y redibujos.
  2. Omite componentes relevantes del código actual: `AnswerReceiver.kt`, `RideScreen.kt`, `POST /api/voz` (timeout 6 s) y `POST /api/action` (2 POSTs en `pet()`), que `DeskRepo.open()` aplica `4000 ms` tanto a `connectTimeout` como a `readTimeout` (hasta 8 s por GET, no 4 s), `WatchBatScreen`, y los permisos sensibles en `AndroidManifest.xml` (`ACCESS_BACKGROUND_LOCATION`, `ACCESS_LOCAL_NETWORK`, `RECEIVE_BOOT_COMPLETED`).
  3. Frente a `implementation-readiness-standard.md`, faltan lista explícita de archivos a `Modify`, decisiones cerradas para cada violación (SSE vs. sondeo, timeouts exactos, política de `StepAlarm`) y un plan de pruebas JUnit/dispositivo.
- **Costo estimado:** Sin gasto directo en reloj, pero impide comprobar objetivamente las mejoras y deja decisiones abiertas al implementador.
- **Propuesta:** Añadir a `wear-energia.md` el inventario completo corregido, las decisiones cerradas por archivo (`Modify`) y una sección de medición (`M1`) con comandos `adb shell dumpsys` y logs en `holdWifi`/`releaseWifi`/`refresh*`.
- **Cómo verificarlo:** Confirmar que tras un `adb shell dumpsys batterystats --reset` y 1 h de prueba estándar se pueden medir todas las reglas en logs y `dumpsys`, y que el plan no deja decisiones abiertas.

---

## Severidad Baja

### 16. Recomposiciones de toda la `ToolList` por estados frecuentes en `PlaceGoScreen`, `KoalaScreen`, `RideScreen` y `AgentsScreen`
- **ID de regla:** `U2`
- **Archivo:línea:** [PlacesRepo.kt:117](../../phone/wear/src/main/java/com/jjas/tools/wear/places/PlacesRepo.kt#L117), [PlacesScreens.kt:140, 154-209](../../phone/wear/src/main/java/com/jjas/tools/wear/places/PlacesScreens.kt#L140-L209), [KoalaScreen.kt:118-215](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/KoalaScreen.kt#L118-L215), [RideScreen.kt:38-88](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideScreen.kt#L38-L88), [DeskScreens.kt:77, 163-312](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L77-L312)
- **Qué pasa:** Estados que cambian rápido (`heading` a ~16 Hz en `PlaceGoScreen`, `frame` cada 750 ms en `KoalaScreen`, `now` cada 1 s en `RideScreen` y cada 2.5–5 s en `AgentsScreen`) se leen en el nivel raíz de cada pantalla, recomponiendo toda la `ToolList` y recalculando `mirror()`/`bikeState()` cuando solo cambia un ícono, una flecha o un texto. En `PlacesScreens.kt:156`, `acc[0] += angleDelta(...)` además muta estado durante composición.
- **Costo estimado:** Carga adicional de CPU/GPU en composición y layout mientras la pantalla está encendida (especialmente en `PlaceGoScreen` a ~16 Hz y `KoalaScreen` cada 750 ms).
- **Propuesta:** Aislar cada estado en un sub-composable hoja (`KoalaSprite(pose)`, `CompassArrow` con `Modifier.graphicsLayer { rotationZ = ... }` y filtro de delta ≥ 1–2°, texto de duración aislado en `RideScreen`).
- **Cómo verificarlo:** Contadores de recomposición en Layout Inspector de Android Studio o percentiles de tiempo de frame en `adb shell dumpsys gfxinfo com.jjas.tools.phone reset`.

### 17. Fondo gris oscuro `#1E1F22` en los 3 widgets Glance en lugar de negro puro `#000000`
- **ID de regla:** `U3`
- **Archivo:línea:** [Widgets.kt:74, 126](../../phone/wear/src/main/java/com/jjas/tools/wear/tiles/Widgets.kt#L74-L126)
- **Qué pasa:** `private val BG = Color(0xFF1E1F22)` pinta el fondo completo de `KoalaWidget`, `AgentsWidget` y `BikeWidget` en gris oscuro en lugar de negro puro AMOLED (`Color.Black`).
- **Costo estimado:** Bajo (solo mientras el usuario mira los widgets, pero mantiene encendidos todos los píxeles OLED del fondo de la tarjeta).
- **Propuesta:** Evaluar cambiar a `Color.Black` (`0xFF000000`) o documentar explícitamente la excepción estética del estilo de tarjetas de Wear OS 7 en `wear-energia.md`.
- **Cómo verificarlo:** Inspección visual en reloj o captura de pantalla del widget verificando píxeles `#000000`.

### 18. Precisión documental de rutas de clases y dependencias de Tiles/ProtoLayout posiblemente redundantes
- **ID de regla:** `IRS` (precisión documental y dependencias)
- **Archivo:línea:** [wear-energia.md:55](../../docs/designs/wear-energia.md#L55), [build.gradle.kts:71-72](../../phone/wear/build.gradle.kts#L71-L72)
- **Qué pasa:** `wear-energia.md:55` menciona `StepAlarm` sin indicar que reside en `StepCounter.kt` (igual que `ShadowReceiver` en `ShadowRide.kt` y los widgets/complicaciones en `tiles/Widgets.kt` y `tiles/Complications.kt`). Además, `build.gradle.kts:71-72` declara `androidx.wear.tiles:tiles:1.6.2` y `androidx.wear.protolayout:protolayout:1.4.2`, aunque los 3 servicios usan `GlanceWearWidgetService` y ningún `.kt` importa `tiles`/`protolayout`.
- **Costo estimado:** Impacto nulo en pila (posible reducción menor de APK/métodos si no las requiere `glance.wear` en runtime).
- **Propuesta:** Aclarar los archivos reales en `wear-energia.md` y comprobar si `tiles`/`protolayout` pueden eliminarse de `build.gradle.kts`.
- **Cómo verificarlo:** Ejecutar `./gradlew :wear:assembleDebug` y probar los 3 widgets en reloj tras retirar ambas dependencias (si aplica).

---

## Bien hecho

1. **Sin wakelocks propios ni pantalla forzada encendida (`D3`):** No existe ningún `PowerManager.WakeLock` ni `FLAG_KEEP_SCREEN_ON` en `phone/wear`; el monitoreo pasivo delega en Health Services ([PassiveService.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/PassiveService.kt)) y la rodada en `ExerciseClient` ([RideService.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideService.kt)).
2. **GPS pasivo para rodadas de Samsung Health (`S2`):** [ShadowRide.kt:53](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/ShadowRide.kt#L53) utiliza `Priority.PRIORITY_PASSIVE` para reutilizar fixes ya pedidos por otra app sin encender un segundo GPS activo, con filtrado de precisión/jitter en [GeoCalc.kt:100-108](../../phone/wear/src/main/java/com/jjas/tools/wear/places/GeoCalc.kt#L100-L108).
3. **Lectura puntual y cancelable del sensor de pasos (`S1`, `S3`):** [StepCounter.kt:46-58](../../phone/wear/src/main/java/com/jjas/tools/wear/koala/StepCounter.kt#L46-L58) usa `SENSOR_DELAY_NORMAL`, retira el listener en el primer evento (`L50`) y garantiza su limpieza en `invokeOnCancellation` (`L56`).
4. **Apagado automático por inactividad en `DeskService` (`D2`):** [DeskService.kt:85-89, 175](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L85-L89) detiene el servicio y desactiva `alerts` automáticamente tras 2 h sin agentes trabajando (`IDLE_STOP_MS`).
5. **Complicaciones y widgets locales sin red (salvo `AgentsWidget`) + UI AMOLED + R8 (`W2`, `W3`, `U3`):** Las tres complicaciones ([Complications.kt:70-109](../../phone/wear/src/main/java/com/jjas/tools/wear/tiles/Complications.kt#L70-L109)) y los widgets de Koala y Bici ([Widgets.kt:212-234, 280-311](../../phone/wear/src/main/java/com/jjas/tools/wear/tiles/Widgets.kt#L212-L311)) leen únicamente caché local; las pantallas usan tema oscuro Wear M3 sin fondos claros grandes, y [build.gradle.kts:25-36](../../phone/wear/build.gradle.kts#L25-L36) habilita R8 tanto en `debug` como en `release`.
