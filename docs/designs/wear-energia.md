# Diseño: qué corre en el reloj y cuándo (energía)

App **JJAS Tools** para Galaxy Watch Ultra 2 (Wear OS 7, API 37), módulo
`phone/wear`. Este documento describe todo lo que la app hace con la red, la
CPU, los sensores y la pantalla, para auditarlo contra
[`docs/standards/bateria-wear.md`](../standards/bateria-wear.md).
Versión 3 (2026-12-02), después de las auditorías
[1](../auditorias/2026-12-02-bateria-gemini.md) y [2](../auditorias/2026-12-02-bateria-gemini-2.md).

Rutas de código relativas a `phone/wear/src/main/java/com/jjas/tools/wear/`.

## Contexto
- El reloj habla con un servidor en la PC del usuario (monitor_cel, Node,
  puerto 4747, red local): `GET /api/state` (~6 KB) y el canal SSE ligero
  `/events/reloj` (~0.5 KB por evento, solo cuando cambia algo, latido `: latido`
  cada 25 s).
- El reloj suele estar en Bluetooth con el teléfono; para la red local pide
  Wi‑Fi con `requestNetwork(TRANSPORT_WIFI)` mediante un contador
  (`DeskRepo.holdWifi/releaseWifi`).
- Health Services en el Galaxy entrega pasos y distancia en 0 a otras apps; sí
  avisa dormido / despierto / ejercicio. La app **no cuenta pasos** ni usa alarmas.

## Regla común de pantallas
`ui/Visible.kt`: `WhileVisible` (bucle solo en `RESUMED`, con
`repeatOnLifecycle`) y `HoldWifiWhileVisible`. Todo lo que consulta, anima o
pide Wi‑Fi en una pantalla se detiene al apagarse la pantalla.

## Componentes

### 1. Agentes (`desk/`)
- **`DeskRepo.fetch(allowSearch)`**: `GET /api/state` (timeout 4 s de conexión y
  4 s de lectura). Si falla, prueba las otras PCs guardadas; solo una pantalla
  visible (`allowSearch = true`) puede barrer la red /24 (253 conexiones de
  1.5 s), máx. una vez cada 2 min (`lastSearch` lo actualiza `search()`).
  Guarda el JSON a disco como máximo cada 60 s.
- **`waitWifi()`**: si nadie pidió Wi‑Fi (`holders == 0`) y la red activa no es
  Wi‑Fi, regresa de inmediato.
- **`DeskRepo.stream()`**: lee `/events/reloj` (timeout de lectura 60 s) y entrega
  cada evento; se corta cuando el llamador lo pide o se cae la conexión.
- **Pantalla «Koala y agentes» (`DeskScreens.kt`, única; `KoalaScreen` ya no existe)**:
  con la pantalla visible pide Wi‑Fi, hace una lectura y luego escucha
  `/events/reloj`; el vigilante de `stream()` cierra el socket al pausarse. Sin PC:
  espera creciente 5→30 s; solo la primera lectura sin PC conocida puede barrer.
  Dictado, IP escrita y respuesta a permisos piden su propio Wi‑Fi (`AnswerReceiver`:
  máx. 7 s). Animación del Koala cada 750 ms con la pantalla visible.
- **«Avisarme» (`DeskService.kt`)**, servicio en primer plano (`specialUse`) que
  enciende el usuario:
  - una lectura; si alguien trabaja, abre `/events/reloj` y procesa cada cambio
    hasta 90 s después de que el trabajo termina; luego vuelve a leer;
  - si el canal no existe (servidor viejo), consulta cada 3 s (Claude + token),
    5 s (voz) o 10 s (agente) y reintenta el canal en 10 min;
  - sin nadie trabajando: cada 60 s; tras 3 fallos, cada 3 min; en esas pausas
    suelta el Wi‑Fi (`releaseWifi` / `holdWifi` alrededor del `delay`);
  - se apaga tras 2 h sin agentes ni trabajos de voz, a las 6 h en total o tras
    30 min sin alcanzar la PC; su Wi‑Fi lo lleva con una bandera propia (sin fugas);
  - si el canal no conecta o se cae en < 15 s, consulta y reintenta en 2 min;
  - notificación en curso solo si cambia su texto; widgets solo si cambia quién
    trabaja, el aviso o el permiso.
- **`AnswerReceiver`**: responde un permiso (POST con timeout 4 s); el Wi‑Fi lo
  tiene «Avisarme».

### 2. Koala (`koala/`)
- Health Services pasivo **sin tipos de datos** (`dataType=[]`): solo
  `UserActivityInfo` (dormido, despierto, ejercicio). `PassiveService` calcula el
  sueño y detecta bici de otra app.
- `ActivityRepo.save()` no escribe ni redibuja si el estado no cambió.
- `BootReceiver` también vuelve a registrar Health Services tras reiniciar.
- `BootReceiver`: tras reiniciar, olvida una bici de otra app a medias.

### 3. Bici (`battery/`)
- **Rodada** (`RideService.kt`, `location`): ejercicio BIKING con GPS. Termina sola
  tras 30 min sin avanzar 20 m o a las 6 h. Notificación solo si cambia el texto.
- **Bici de otra app** (`ShadowRide.kt`): `PRIORITY_PASSIVE`, intervalo 5 s, lotes
  de hasta 30 s (`setMaxUpdateDelayMillis`), a un `BroadcastReceiver`; guarda solo
  si la distancia cambió; caduca a las 6 h.
- `BattRepo.updateBike()` no hace nada si el valor es igual.

### 4. Lugares (`places/`)
- `rememberLocation(enabled, precise)` y `rememberHeading(loc, enabled)` con
  `LifecycleResumeEffect`: se apagan con la pantalla. Lista: balanceado, 10 s /
  10 m. Flecha: alta precisión, 2 s / 2 m. Brújula apagada al llegar.

### 5. Widgets y complicaciones (`tiles/`)
- Widgets (Glance Wear) de Koala, Agentes y Bici: **sin red**, solo datos
  guardados.
- Complicaciones: Bici y Claude `UPDATE_PERIOD_SECONDS` 0 (solo por empuje),
  Koala 3600, más empujes desde `refreshKoala/Bike/Agents`.

## Decisiones (y por qué)
- Canal en vivo solo mientras alguien trabaja: mantener una conexión abierta
  requiere Wi‑Fi; con nadie trabajando, una lectura por minuto con el Wi‑Fi
  suelto gasta menos.
- Sin pasos: contarlos requería alarmas periódicas; el Koala come de bici y commits.
- GPS pasivo para bici de otra app: no encender un segundo GPS.

## Fuera de alcance
- El servidor de la PC (otro repositorio) y la app del teléfono.
