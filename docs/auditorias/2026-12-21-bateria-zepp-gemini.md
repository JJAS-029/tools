# Auditoría de batería (Amazfit Bip Max + teléfono)

Revisión de solo lectura contra [bateria-wear.md](../../docs/standards/bateria-wear.md) (adaptado a **Amazfit Bip Max / Zepp OS 6, API 4.4, AMOLED 432×514** + **Samsung S23 / Android**) y contraste frente al diseño en [zepp/README.md](../../zepp/README.md).

---

## Hallazgos

### 1. Carátula: temporizador duplicado (`setInterval` + `MINUTEEND`) sin pausa al apagar la pantalla o entrar en AOD
- **ID:** `D4 / U1 / W3`
- **Severidad:** Alta
- **Dónde:** [watchface/index.js](../../zepp/caratula/watchface/index.js#L175-L209) y [zepp/README.md](../../zepp/README.md#L34-L42)
- **Qué pasa:** `build()` registra a la vez `this.timer = setInterval(update, 60000)` (l. 200) y `T.addEventListener(T.event.MINUTEEND, update)` (l. 203), mientras `WIDGET_DELEGATE` solo define `resume_call: update` sin `pause_call` (l. 205). [zepp/README.md](../../zepp/README.md#L34-L42) no menciona ningún temporizador en la carátula. Como `IMG_TIME` ya pinta la hora de forma nativa, `update()` solo actualiza la fecha (cambia 1 vez/día) y el arco solar (`show_level: NORMAL`, invisible con pantalla apagada o en AOD; además el punto solar recorre 190 px en ~12 h, es decir, ~1 px cada 3.8 min).
- **Costo estimado:** Despierta el motor JS de la carátula (activa 24/7) 1–2 veces por minuto (1,440–2,880 despertares/día), incluso con la pantalla apagada o en AOD.
- **Propuesta:** Eliminar `setInterval(update, 60000)`. Actualizar fecha y arco solar en `resume_call` de `WIDGET_DELEGATE` (con un `setInterval` opcional de 5–10 min que se detenga en `pause_call` si la pantalla permanece encendida) y usar `T.event.DAYCHANGE` en lugar de `MINUTEEND` para refrescar la fecha en AOD solo a medianoche.
- **Cómo verificarlo:** Contar invocaciones de `update()` con `console.log` durante 10 min con pantalla apagada/AOD (debe bajar de 10–20 ejecuciones a 0) y comparar el porcentaje de batería consumido en 24 h de reposo en el Bip Max.

### 2. Koala y agentes: sondeo fijo cada 15 s sin espera creciente en error/offline ni límite de inactividad
- **ID:** `R1 / R4`
- **Severidad:** Alta
- **Dónde:** [koala.js](../../zepp/jjas-tools/page/koala.js#L6), [koala.js](../../zepp/jjas-tools/page/koala.js#L33-L50) y [app-side/index.js](../../zepp/jjas-tools/app-side/index.js#L23)
- **Qué pasa:** `start()` ejecuta `setInterval(() => this.load(), 15000)` sin detenerse ni espaciar reintentos cuando `this.error` es `'offline'` o incluso `'sin_pc'` (cuando no hay IP configurada), sin guard de petición en curso y sin límite máximo de inactividad. Además, frenar el intervalo al apagar la pantalla depende únicamente de `Page.onPause()` (l. 34), cuyo disparo al apagarse la pantalla en Zepp OS API 4.4 queda **sin verificar** (el runtime/ZML no está en el repo; en la carátula se usó `WIDGET_DELEGATE`).
- **Costo estimado:** Con la PC apagada o fuera del Wi-Fi, cada 15 s despierta el enlace BLE del reloj, el servicio Zepp en el teléfono y un intento HTTP de hasta 8 s (`app-side/index.js:23`, timeout de 12 s en reloj): radio ocupado >50 % del tiempo de forma continua; si `onPause` no corre al apagarse la pantalla, continúa indefinidamente con la pantalla apagada.
- **Propuesta:** Cambiar `setInterval` por `setTimeout` encadenado con bandera `inFlight`: detener el sondeo si `error === 'sin_pc'`; aplicar espera creciente en `'offline'` (15 s → 30 s → 60 s → 120 s, reiniciada al tocar «Actualizar»); poner un tope de inactividad (p. ej. 10–15 min) y confirmar o reforzar la pausa al apagar pantalla con `WIDGET_DELEGATE` (`pause_call`).
- **Cómo verificarlo:** Abrir `page/koala` con la PC apagada y dejar 5 min (y repetir apagando la pantalla) midiendo peticiones `koala` en los logs del `app-side` y `adb shell dumpsys batterystats` del paquete Zepp en el S23 (debe pasar de 4 peticiones/min fijas a ≤ 0.5/min en offline y 0 con pantalla apagada).

### 3. Gym (`gymset.js`): intervalo de 1 s siempre vivo aunque no haya descanso, leyendo `LocalStorage` 2 veces/s
- **ID:** `D4 / U1 / A2`
- **Severidad:** Alta
- **Dónde:** [gymset.js](../../zepp/jjas-tools/page/gymset.js#L25-L44), [gymset.js](../../zepp/jjas-tools/page/gymset.js#L127-L152) y [gymwatch.js](../../zepp/jjas-tools/utils/gymwatch.js#L29-L32)
- **Qué pasa:** `tick()` crea `this.timer = setInterval(show, 1000)` en `build()`, `onResume()`, `draw()` y `drawList()` sin comprobar si hay descanso en curso, y nunca llama a `stopTick()` al terminar ni al pulsar «Saltar descanso» (l. 127). Cada segundo `show()` llama `restLeft()` y luego `store.gymRest()` —2 lecturas a flash `LocalStorage.getItem` + `JSON.parse` por segundo— aun sin descanso. [zepp/README.md](../../zepp/README.md#L26-L32) no documenta este bucle continuo y, como en `koala.js`, el disparo de `Page.onPause()` al apagarse la pantalla queda **sin verificar**.
- **Costo estimado:** 60 despertares de CPU y 120 lecturas+parseos de `LocalStorage` por minuto durante toda la sesión de gimnasio (~3,000 despertares y ~6,000 lecturas de flash por entrenamiento de 50 min), incluso fuera de los descansos.
- **Propuesta:** Iniciar `this.timer` solo cuando `restLeft() > 0`, cachear `until` en memoria (`this.restUntil`) para no leer `LocalStorage` cada segundo, y llamar `this.stopTick()` cuando `left <= 0` o al pulsar «Saltar descanso».
- **Cómo verificarlo:** Contar ejecuciones de `show()` y `ls.getItem('gymRest')` durante 1 min sin descanso y 90 s con descanso: debe bajar de 60 ticks/min y 120 lecturas/min a 0 ticks/min sin descanso y 1 lectura de `LocalStorage` al iniciar el descanso.

### 4. Teléfono (`RideSync.kt`): `WorkManager` cada hora las 24 h, N+1 consultas a Health Connect, `UPDATE` en vez de `KEEP` y envío residual a Wear OS
- **ID:** `D4 / D1 / R2`
- **Severidad:** Alta
- **Dónde:** [RideSync.kt](../../phone/app/src/main/java/com/jjas/tools/phone/rides/RideSync.kt#L98-L142), [RideSync.kt](../../phone/app/src/main/java/com/jjas/tools/phone/rides/RideSync.kt#L157-L171) y [AndroidManifest.xml](../../phone/app/src/main/AndroidManifest.xml#L58-L65)
- **Qué pasa:** `RideWorker` despierta la app del teléfono cada 1 h (`PeriodicWorkRequestBuilder<RideWorker>(1, TimeUnit.HOURS)`) para leer Health Connect y reabrir `BalanceServer`, pero [zepp/README.md](../../zepp/README.md#L47-L49) describe `/rodadas` como lectura al momento sin mencionar trabajo horario. Además: (a) por cada sesión de bici de los últimos 2 días ejecuta `hc.aggregate()` aunque el `id` ya esté en `known` (l. 101–107); (b) cuando detecta cambios llama `sendToWatch()` hacia `Wearable.getDataClient` (Wear OS, ya sustituido por el Amazfit) bloqueando hasta 20 s en `Tasks.await` (l. 129), lo que también puede hacer expirar el timeout de 8 s de `BalanceServer.rides()`; (c) el comentario en l. 117 dice `KEEP: doesn't restart it`, pero l. 138 pasa `ExistingPeriodicWorkPolicy.UPDATE`.
- **Costo estimado:** 24 despertares del proceso + consultas N+1 IPC a Health Connect al día en el Samsung S23 (incluso de noche), activación inútil de Google Play Services Wearable (hasta 20 s de bloqueo por rodada nueva) y reescritura del trabajo en WorkManager en cada `sync()`.
- **Propuesta:** Cambiar `UPDATE` a `ExistingPeriodicWorkPolicy.KEEP`; omitir `hc.aggregate()` para sesiones ya guardadas en `before` con `km > 0`; desactivar/quitar el envío `Wearable.getDataClient` y `RideAskService` si ya no se usa el Galaxy Watch; y aumentar el periodo de `RideWorker` a 6–12 h (o eliminarlo si solo se consulta `/rodadas` al abrir la app del teléfono, ya que Android termina procesos en caché en minutos y un despertar horario tampoco garantiza disponibilidad continua del socket).
- **Cómo verificarlo:** En el S23, ejecutar `adb shell dumpsys jobscheduler | findstr jjas` y `adb shell dumpsys batterystats --charged com.jjas.tools.phone` en una ventana de 24 h: los jobs/despertares deben caer de ~24/día a ≤ 2–4/día y no deben aparecer bloqueos `data layer:` en `adb logcat -s RideSync`.

### 5. Carátula: instanciación repetida de sensor `WEATHER`, listener `TIME` sin quitar y `setProperty` sin comprobar cambios
- **ID:** `S1 / W1`
- **Severidad:** Media
- **Dónde:** [watchface/index.js](../../zepp/caratula/watchface/index.js#L107-L135) y [watchface/index.js](../../zepp/caratula/watchface/index.js#L175-L209)
- **Qué pasa:** `sunTimes(now)` llama `hmSensor.createSensor(hmSensor.id.WEATHER)` en cada llamada a `update()` (l. 128) sin reutilizar la instancia ni cachear las horas solares del día. `T = hmSensor.createSensor(hmSensor.id.TIME)` añade `MINUTEEND` (l. 202–203) sin guardar referencia ni llamar `removeEventListener` en `onDestroy()`. Además, `makeDate()` y `update()` invocan `setProperty` en 9 widgets (fecha NORMAL y AOD, `rise`, `set`, `dot`) en cada ejecución aunque ningún valor o coordenada haya cambiado.
- **Costo estimado:** Hasta 1,440–2,880 instancias de sensor `WEATHER` y >12,000 llamadas `setProperty` innecesarias por día, además de un listener de sensor sin liberar al destruir la carátula.
- **Propuesta:** Crear el sensor `WEATHER` una sola vez y cachear `{ day, rise, set }` por día (o cada 3–6 h); guardar `this.timeSensor` y llamar `removeEventListener` en `onDestroy()`; guardar el último valor pintado (`lastDay`, `lastSun`, `lastDot`) y omitir `setProperty` cuando no cambie.
- **Cómo verificarlo:** Instrumentar con contadores en logs durante 10 min: `createSensor(WEATHER)` debe ser 1 por sesión de carátula y `setProperty` sobre fecha/amanecer/atardecer debe ser 1 por día (y `dot` solo al cambiar `Math.round(x)` o `Math.round(y)`).

### 6. Carátula AOD: la fecha usa glifos gruesos y brillantes del modo normal
- **ID:** `U3`
- **Severidad:** Media
- **Dónde:** [watchface/index.js](../../zepp/caratula/watchface/index.js#L154) y [gen.py](../../zepp/caratula/design/gen.py#L315), [gen.py](../../zepp/caratula/design/gen.py#L321-L324)
- **Qué pasa:** Para la hora en AOD, `gen.py:315` genera dígitos delgados y tenues (`wght=260`, `#8AA888`), pero la capa AOD de la fecha (`makeDate(t, AOD)`, l. 154) reutiliza `t${t}/date/`, renderizada con `wght=720` y colores pastel a pleno brillo (`#BFE3BC`, `#D3C6F5`, `#BFE1EF`, `#F8CBA6`).
- **Costo estimado:** Corriente AMOLED continua innecesaria en la fila de fecha durante todas las horas de AOD y mayor desgaste/riesgo de quemado en esa zona fija (el OPR exacto de las imágenes `.png` queda **sin verificar** por no leer `.png`).
- **Propuesta:** Generar en `gen.py` un set `aod/date/` con `wght=300`–`350` y el mismo color tenue `(0x8A, 0xA8, 0x88)` (o más bajo) y usarlo en `makeDate` cuando `level === AOD`.
- **Cómo verificarlo:** Calcular en `gen.py` con Pillow el porcentaje de píxeles encendidos (OPR) y luminancia media de `maqueta_aod.png` antes y después, y comparar el drenaje de batería del Bip Max en 8 h nocturnas con AOD activo.

### 7. Metro (`trip.js`): `startTrip` puede dejar alarmas `@zos/alarm` huérfanas
- **ID:** `D1`
- **Severidad:** Media
- **Dónde:** [utils/trip.js](../../zepp/jjas-tools/utils/trip.js#L55-L73) y [zepp/README.md](../../zepp/README.md#L19-L20)
- **Qué pasa:** [zepp/README.md](../../zepp/README.md#L19-L20) indica «alarma única», pero `startTrip(r)` crea `{ from, to, pos: 0, alarm: 0 }` y llama `schedule(...)` sin cancelar el `alarm` previo que pudiera seguir guardado en `store.trip()`. Como `alarmSet` usa `store: true` (l. 62), la alarma del viaje anterior sobrevive incluso a reinicios.
- **Costo estimado:** Si el usuario empieza un viaje nuevo sin terminar el anterior, queda una alarma fantasma que despertará la pantalla, abrirá `page/trip` y ejecutará `bigBuzz()` (1.5 s) fuera de tiempo.
- **Propuesta:** Al inicio de `startTrip(r)`, cancelar cualquier alarma previa (`const prev = store.trip(); if (prev && prev.alarm) try { alarmCancel(prev.alarm) } catch (e) {}`).
- **Cómo verificarlo:** Iniciar un viaje de 4 estaciones (alarma en ~4 min), sin terminarlo iniciar otro de 10 estaciones (alarma en ~16 min) y esperar 5 min con pantalla apagada: el reloj no debe despertarse ni vibrar al minuto 4.

### 8. Gym (`gym.js` / `gymwatch.js` / `gymsum.js`): petición BLE+HTTP larga en cada apertura y envío duplicado al terminar
- **ID:** `R2 / R4`
- **Severidad:** Media
- **Dónde:** [gym.js](../../zepp/jjas-tools/page/gym.js#L28-L35), [app-side/index.js](../../zepp/jjas-tools/app-side/index.js#L48), [gymwatch.js](../../zepp/jjas-tools/utils/gymwatch.js#L44-L60) y [gymsum.js](../../zepp/jjas-tools/page/gymsum.js#L26)
- **Qué pasa:** (1) `page/gym` ejecuta `this.load(false)` en cada `build()` (timeout de 25 s en reloj / 20 s en teléfono) aunque `store.gymWeek()` ya tenga la rutina actualizada hoy —en el gimnasio, sin acceso a la PC, cada apertura fuerza 20 s de intento de red. (2) Al terminar sesión, `finishSession()` llama `sendPending(page)` (`gymwatch.js:44`) y acto seguido `gymset.js:77` hace `replace({ url: 'page/gymsum' })`, donde `gymsum.js:26` vuelve a llamar `sendPending(this)` de inmediato.
- **Costo estimado:** Ráfagas de BLE + 20 s de radio en el teléfono cada vez que se abre Gym fuera de casa, más dos peticiones BLE+HTTP simultáneas para la misma sesión al terminarla.
- **Propuesta:** En `gym.js`, omitir `this.load(false)` cuando `week` ya corresponde al día actual (`dayStr(new Date(week.at)) === dayStr(new Date())`), manteniendo el botón «Actualizar desde la PC» para forzar recarga. Eliminar `sendPending(page)` de `finishSession()` (dejándolo solo en `gymsum.js` y `gym.js`) o deduplicar por `id` en vuelo.
- **Cómo verificarlo:** Abrir `page/gym` dos veces el mismo día y terminar una sesión revisando logs de `app-side`: `gym_hoy` solo debe salir en la primera apertura y `gym_sesion` solo 1 vez al cerrar la sesión.

### 9. Koala (`koala.js`): reconstrucción completa de widgets cada 15 s sin cambios y posible doble carga inicial
- **ID:** `U2 / W1`
- **Severidad:** Media
- **Dónde:** [koala.js](../../zepp/jjas-tools/page/koala.js#L29-L33), [koala.js](../../zepp/jjas-tools/page/koala.js#L42-L49) y [ui.js](../../zepp/jjas-tools/utils/ui.js#L46-L50)
- **Qué pasa:** Cada respuesta de `load()` (cada 15 s) llama `this.draw()`, que destruye todos los widgets (`ui.deleteWidget`) y los vuelve a crear desde cero reseteando el scroll, incluso si `r.state` y `this.error` no cambiaron. Además, `build()` llama `this.load()` (l. 30) y `onResume()` también lo llama (l. 33), pudiendo duplicar la petición inicial.
- **Costo estimado:** Destrucción y recreación de ~20–30 widgets y repintado completo cada 15 s sin cambio visual, más una posible petición BLE+HTTP doble al entrar.
- **Propuesta:** Comparar una huella del estado (`JSON.stringify([this.error, this.data, this.hasToken])`) antes de llamar `this.draw()`, y evitar peticiones solapadas con una bandera `inFlight`.
- **Cómo verificarlo:** Contar llamadas a `this.draw()` durante 2 min con estado fijo en la PC: debe bajar de 8–9 redibujos completos a 1.

### 10. Teléfono (`BalanceServer.kt`): `/rodadas` sin enfriamiento ni control de timeout real, y socket sin condición de parada propia
- **ID:** `D2 / D4`
- **Severidad:** Media
- **Dónde:** [BalanceServer.kt](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L39-L65)
- **Qué pasa:** `BalanceServer.start()` corre `while (true) { server.accept() }` sin `stop()` ni cierre por inactividad (aunque `accept()` dormido casi no gasta CPU, su diseño empujó el `RideWorker` horario). Además, cada `GET /rodadas` lanza un hilo nuevo y ejecuta un `RideSync.sync(ctx)` completo sin caché/coalescencia; y si `withTimeoutOrNull(8_000)` vence (devolviendo `null` sin excepción), `runCatching.isSuccess` resulta `true` mientras `RideSync.ui.value.hasAccess` sigue en `false` en un proceso recién arrancado, devolviendo `access: false` al reloj y provocando reintentos manuales.
- **Costo estimado:** Ráfagas redundantes de IPC a Health Connect al abrir/refrescar `page/bike` y reintentos BLE→loopback evitables si `sync()` supera los 8 s.
- **Propuesta:** Coalescer peticiones concurrentes y cachear el resultado de `RideSync.sync(ctx)` en memoria 30–60 s dentro de `BalanceServer.rides()`; calcular `fresh` comprobando `withTimeoutOrNull(...) != null` y verificar el permiso real antes de devolver `access: false`.
- **Cómo verificarlo:** Disparar dos consultas seguidas a `http://127.0.0.1:4790/rodadas` (o tocar «Buscar rodadas» tras abrir `page/bike`) revisando `adb logcat -s RideSync MiCard`: solo debe registrarse 1 lectura de Health Connect en 60 s.

### 11. Bici (`page/bike.js`): escritura en `LocalStorage` en cada apertura aunque no haya rodadas nuevas
- **ID:** `A1`
- **Severidad:** Baja
- **Dónde:** [page/bike.js](../../zepp/jjas-tools/page/bike.js#L33-L35) y [utils/bike.js](../../zepp/jjas-tools/utils/bike.js#L90-L106)
- **Qué pasa:** `fetchRides()` llama siempre a `store.setBike(res.bike)` aunque `res.added.length === 0`, `importFrom` ya estuviera fijado y `seen` no haya cambiado.
- **Costo estimado:** 1 serialización JSON y escritura a flash del reloj en cada apertura de Bici sin cambios.
- **Propuesta:** Devolver un booleano `changed` en `importRides()` (verdadero solo si se inicializó `importFrom`, se añadió una rodada o cambió `seen`) y guardar solo si `res.changed`.
- **Cómo verificarlo:** Registrar las llamadas a `store.setBike` al abrir `page/bike` dos veces seguidas sin rodadas nuevas: la segunda apertura no debe escribir.

### 12. Carátula: imagen de fondo `bg/theme{i}.png` (432×514) cargada bajo el `FILL_RECT` negro con `bg/black.png` sin usar
- **ID:** `U2 / U3`
- **Severidad:** Baja
- **Dónde:** [watchface/index.js](../../zepp/caratula/watchface/index.js#L36-L42), [watchface/index.js](../../zepp/caratula/watchface/index.js#L142) y [gen.py](../../zepp/caratula/design/gen.py#L304), [gen.py](../../zepp/caratula/design/gen.py#L453-L455)
- **Qué pasa:** `WATCHFACE_EDIT_BG` usa `path: bg/theme${i}.png` (432×514 con toda la maqueta en color) pese a que la línea 142 la tapa entera con `FILL_RECT` negro (`0x000000`), mientras que `bg/black.png` se genera en `gen.py:304` pero no se usa. *(Nota: en modo normal los 5 bloques pastel rellenos de [gen.py](../../zepp/caratula/design/gen.py#L23-L28) ocupan ~23 % del área AMOLED a ~80–88 % de luminancia; al ser parte deliberada del diseño Material 3 Expressive, no se propone quitarlos.)*
- **Costo estimado:** Decodificación y composición extra de una textura 432×514 oculta en cada activación de la carátula, más espacio en flash/RAM.
- **Propuesta:** Referenciar `path: 'bg/black.png'` en `bg_config` (manteniendo `preview: edit/theme${i}.png` para el selector de temas) y dejar de generar `bg/theme0..3.png` en `gen.py`.
- **Cómo verificarlo:** Recompilar con `python zepp/preview.py caratula`, verificar que la vista previa del editor de colores sigue intacta y confirmar la reducción de 4 PNGs de 432×514 en `assets/`.

### 13. Metro (`metro.js` / `card.js`) y vibración (`ui.js`): doble consulta BLE de saldo y `bigBuzz` sin control de timer
- **ID:** `R2 / S1`
- **Severidad:** Baja
- **Dónde:** [metro.js](../../zepp/jjas-tools/page/metro.js#L14), [card.js](../../zepp/jjas-tools/page/card.js#L20) y [ui.js](../../zepp/jjas-tools/utils/ui.js#L154-L158)
- **Qué pasa:** Abrir `page/metro` dispara `refreshBalance(this)` (BLE → `127.0.0.1:4790/saldo`) y al entrar enseguida a `page/card` vuelve a dispararlo segundos después. Además, `bigBuzz()` en `ui.js:158` crea `setTimeout(() => vib.stop(), 1500)` sin limpiar un timer previo (`clearTimeout`), pudiendo cortar llamadas solapadas o no detener el motor si la página se cierra antes de 1.5 s.
- **Costo estimado:** 1 consulta BLE + despertar del servicio Zepp redundante al entrar a Tarjeta MI desde Metro; riesgo menor de vibración residual al salir de una alerta.
- **Propuesta:** Guardar en memoria la hora del último `refreshBalance` y omitir el refresco automático en `card.js` si ya se ejecutó hace < 30 s (dejando activo el botón manual). En `ui.js`, almacenar y limpiar el `timerId` de `bigBuzz()` antes de programar uno nuevo.
- **Cómo verificarlo:** Navegar `Metro → Tarjeta MI` mirando `adb logcat -s MiCard`: debe registrarse 1 sola petición `GET /saldo` en lugar de 2.

---

## Sin verificar
- Si Zepp OS 6 (API 4.4) con `@zeppos/zml` 0.0.27 invoca `Page.onPause()` al apagarse la pantalla sin cerrar la página (impacta [koala.js](../../zepp/jjas-tools/page/koala.js#L34) y [gymset.js](../../zepp/jjas-tools/page/gymset.js#L28)); el runtime y `node_modules` no están en el repositorio.
- El porcentaje real de píxeles encendidos (OPR) de los `.png` generados por [gen.py](../../zepp/caratula/design/gen.py) (en esta revisión se omiten imágenes `.png`).
- El consumo interno del servicio `app-side` gestionado por la app Zepp en segundo plano en el Samsung S23.

---

## Bien hecho
1. **Hora y complicaciones nativas en la carátula sin red:** [watchface/index.js](../../zepp/caratula/watchface/index.js#L65-L95) y [watchface/index.js](../../zepp/caratula/watchface/index.js#L145-L153) delegan la hora (normal y AOD) a `IMG_TIME` y los 5 datos editables a `TEXT_IMG`/`IMG_LEVEL` del sistema, sin abrir BLE ni red, y el cálculo solar tiene respaldo matemático local ([sun.js](../../zepp/caratula/watchface/sun.js)).
2. **Alarma puntual de sistema sin wakelocks (`@zos/alarm`):** Metro ([utils/trip.js](../../zepp/jjas-tools/utils/trip.js#L62)) y Gym ([utils/gymwatch.js](../../zepp/jjas-tools/utils/gymwatch.js#L11)) despiertan con una sola alarma y `gymset.js` la cancela con `dropRestAlarm()` si el usuario ya está mirando la pantalla; ninguna página fuerza la pantalla encendida ni usa wakelocks.
3. **Fondo negro AMOLED y actualizaciones en sitio (`live` y `stepper`):** [ui.js](../../zepp/jjas-tools/utils/ui.js#L15-L24) usa fondo negro y superficies oscuras en toda la app, y `live()`/`stepper()` (l. 108–141) actualizan solo la propiedad `text` del widget sin redibujar toda la pantalla.
4. **Sin GPS propio ni barridos de red:** Ninguna parte de `zepp/` ni `phone/` enciende GPS ni barre subredes; las rodadas se reutilizan desde Health Connect y la IP de la PC se configura manualmente en [setting/index.js](../../zepp/jjas-tools/setting/index.js).
5. **NFC acotado a primer plano y escritura condicional en el teléfono:** [MainActivity.kt](../../phone/app/src/main/java/com/jjas/tools/phone/MainActivity.kt#L31-L48) activa `enableReaderMode` solo entre `onResume` y `onPause`, [BalanceServer.kt](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L47) escucha únicamente en loopback (`127.0.0.1`) sin Foreground Service, y [RideSync.kt](../../phone/app/src/main/java/com/jjas/tools/phone/rides/RideSync.kt#L111-L112) solo persiste en `SharedPreferences` cuando `changed > 0`.
