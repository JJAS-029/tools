# Diseño: qué corre en el reloj y cuándo (energía)

App **JJAS Tools** para Galaxy Watch Ultra 2 (Wear OS 7, API 37), módulo
`phone/wear`. Este documento describe todo lo que la app hace con la red, la
CPU, los sensores y la pantalla, para auditarlo contra
[`docs/standards/bateria-wear.md`](../standards/bateria-wear.md).

Rutas de código relativas a `phone/wear/src/main/java/com/jjas/tools/wear/`.

## Contexto
- El reloj habla con un servidor en la PC del usuario (monitor_cel, Node,
  puerto 4747, red local). `GET /api/state` devuelve un JSON grande (~15 KB) con
  el estado de los agentes de IA (Claude, Antigravity), cuotas, el Koala de la
  PC, peticiones de permiso y trabajos de voz. El servidor también tiene un canal
  SSE (`/events`) que el reloj **no usa** hoy.
- El reloj suele estar conectado al teléfono por Bluetooth; para alcanzar la red
  local pide Wi‑Fi con `ConnectivityManager.requestNetwork(TRANSPORT_WIFI)`.
- Health Services en el Galaxy entrega a otras apps pasos y distancia en 0; sí
  entrega el estado de actividad (dormido, ejercicio).

## Componentes

### 1. Agentes: lectura de la PC (`desk/`)
- **`DeskRepo.fetch()`**: `GET /api/state` (timeout 4 s), parsea el JSON
  (`DeskCalc.parseDesk`) y lo guarda completo en `SharedPreferences` en cada
  lectura correcta (`last`, `lastTs`). Si falla, puede barrer la red /24 (254
  conexiones TCP de 1.5 s en bloques de 64) como máximo cada 2 min, y probar las
  otras PCs guardadas.
- **`DeskRepo.holdWifi()/releaseWifi()`**: contador de usuarios; mientras haya
  alguno, la `NetworkCallback` del Wi‑Fi queda registrada.
- **Pantalla Agentes (`DeskScreens.kt`)**: al abrirse pide Wi‑Fi y lee cada 5 s
  (2.5 s si Claude trabaja y hay token, o si hay un trabajo de voz). Suelta el
  Wi‑Fi al cerrarse.
- **Servicio «Avisarme» (`DeskService.kt`)**: servicio en primer plano
  (`specialUse`), lo enciende el usuario. Mantiene el Wi‑Fi pedido todo el tiempo
  que vive. Ciclo:
  - cada **3 s** si Claude trabaja y hay token (para contestar permisos: el hook
    de la PC espera 30 s);
  - cada **5 s** si hay un trabajo de voz;
  - cada **10 s** si algún agente trabaja;
  - cada **60 s** si nadie trabaja; cada **3 min** tras 3 fallos;
  - se apaga solo tras **2 h** sin agentes trabajando.
  - Cada lectura puede disparar notificaciones y `refreshAgents()` (widgets y
    complicaciones) cuando cambia quién trabaja o hay permiso.
- Se reinicia al abrir la app si estaba encendido (`MainActivity`).

### 2. Koala (`koala/`)
- **Health Services pasivo** (`ActivityRepo.register`, `PassiveService`): pasos
  diarios, distancia diaria y estado de actividad. Se registra al abrir la
  pantalla Koala; al registrarse pide un `flush`.
- **Pasos** (`StepCounter.kt`): sensor `TYPE_STEP_COUNTER`, una lectura (se
  registra el listener y se quita al primer evento, máx. 10 s). Se lee:
  al abrir la app, en cada aviso de Health Services, cada 30 s con la pantalla
  Koala abierta, y con una alarma `setInexactRepeating(ELAPSED_REALTIME_WAKEUP,
  15 min)` (`StepAlarm`, también tras reiniciar).
- **`ActivityRepo.save()`** escribe `SharedPreferences` y llama
  `refreshKoala()` (widget y complicación del Koala) en **cada** guardado.
- **Pantalla Koala**: animación de dos cuadros cada 750 ms; cada 30 s recarga;
  además pide Wi‑Fi y lee la PC cada 15 s mientras está abierta (mitad «código»
  del Koala).

### 3. Bici (`battery/`)
- **Rodada** (`RideService.kt`): servicio en primer plano (`location`) con un
  ejercicio BIKING de Health Services (GPS, distancia y velocidad). Lo inicia y
  termina el usuario. Actualiza su notificación en cada `ExerciseUpdate`.
- **Bici de otra app** (`ShadowRide.kt`): al detectar EXERCISE + BIKING de otra
  app (Samsung Health), pide ubicación con `PRIORITY_PASSIVE` (intervalo 5 s)
  a un `BroadcastReceiver` y suma la distancia; se quita al terminar el
  ejercicio. Guarda el estado en `SharedPreferences` en cada lote de ubicaciones.
- `BattRepo.updateBike()` guarda y llama `refreshBike()` (widgets y
  complicaciones de bici y Koala).

### 4. Lugares (`places/`)
- Con la pantalla abierta: ubicación `PRIORITY_HIGH_ACCURACY` cada 2 s y sensor
  de rotación (`SENSOR_DELAY_UI`) para la brújula. Se quitan al cerrar.

### 5. Widgets y complicaciones (`tiles/`)
- Widgets (Glance Wear) de Koala, Agentes y Bici. **AgentsWidget** hace
  `DeskRepo.fetch()` (hasta 6 s) en cada `provideWidgetData`.
- Complicaciones Claude libre (`UPDATE_PERIOD_SECONDS` 600), Bici (3600) y
  Koala (1800). Se piden actualizaciones extra desde `refreshKoala/Bike/Agents`.

## Decisiones tomadas (y por qué)
- Sondeo en vez de SSE: más simple y tolera la pérdida de Wi‑Fi del reloj.
- 3 s con Claude trabajando: el hook de permisos espera 30 s.
- Alarma de pasos de 15 min: que el corte de medianoche sea cercano.
- GPS pasivo para bici de otra app: no encender un segundo GPS.

## Fuera de alcance
- El servidor de la PC (otro repositorio) y la app del teléfono.
