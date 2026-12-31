# Auditoría de batería, privacidad y seguridad (Gemini, solo lectura) — 2026-12-30

> **Alcance y notas**: Revisión en modo solo lectura de `phone/app/src/main` (`brief`, `money`, `voice`, `ui`, `metro`, `watch`, `rides`, `MainActivity`, `AndroidManifest.xml`, `build.gradle.kts`), `zepp/jjas-tools` (`page`, `utils`, `app-service`, `app-widget`, `app.json`) y `zepp/caratula/watchface`. Los archivos `zepp/jjas-tools/app-side/index.js` y `setting/index.js` (referenciados en `app.json` para Koala y Gym) no estaban presentes en esta carpeta de auditoría, por lo que no se pudo verificar si el tráfico hacia la PC usa HTTP o HTTPS ni cómo se almacena el token de la PC en Zepp.


## Qué se corrigió (Claude, mismo día)

| # | Estado | Qué se hizo |
|---|---|---|
| 1 | Corregido en parte | El servidor rechaza peticiones de páginas web (`Origin`/`Referer` de un sitio, `Sec-Fetch-Dest` distinto de `empty`, `Sec-Fetch-Mode` `no-cors`/`navigate`): [BalanceServer.kt](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt) `fromWebPage()` con prueba. Hilos acotados (4) y máximo 60 encabezados. **Pendiente:** token compartido con el servicio de Zepp (otra app instalada en el cel todavía podría leer). |
| 2 | Corregido | El mapa pasa el nombre como nodo de texto a `bindTooltip`, y `savePlaces` quita `< > & " '`. |
| 3 | Corregido | Con permiso de Bluetooth, una salida A2DP solo cuenta si es audífono/manos libres (no bocina ni auto). |
| 4 | Corregido | Interruptor aparte «Guardar cada movimiento»; el texto de Ajustes ya dice qué se guarda; terminaciones de tarjeta enmascaradas antes de guardar (`Logic.mask`); pendientes de más de 2 semanas se borran; más palabras de código (cvv, cvc, autoriza, 3ds, pin, dinámico). |
| 5 | Sin cambio | Es para Play Store; la app es de uso personal. Queda como referencia para un sabor de tienda. |
| 6 | Corregido en parte | El hilo de ubicación se cierra; sin GPS (solo red); de noche no se pide la calidad del aire. **Pendiente:** caché de «Hoy» al cambiar de pestaña. |
| 7 | Corregido | La carátula deja de despertar cada minuto con la pantalla apagada (si el reloj avisa el cambio de día) y `lowSwitches` se vacía en `build()`. |
| 8 | Pendiente | Lectura del respaldo por partes (hoy se lee completo en memoria). |
| 9 | Corregido | Sin permiso de ubicación no se usa ninguna posición guardada ni de los lugares. |
| 10 | Corregido | `dataExtractionRules`: nada se copia a la nube ni al pasar a otro cel; la notificación del resumen en pantalla bloqueada solo muestra el título. |
| 11 | Corregido en parte | El volcado de la tarjeta al log solo en la versión de depuración. El lector NFC sigue activo en toda la app (para leer la tarjeta en cualquier pestaña). |
| 12 | Corregido en parte | `fetchPhone()` del reloj espera 2 min entre consultas. Lo demás (RideWorker, battery.js, GPS de place.js) pendiente. |
| 13 | Pendiente | Quitar lo de Wear OS (ya no hay Galaxy Watch). |
| 14 | Corregido en parte | El log de diagnóstico de WhatsApp solo en depuración. TTS sigue vivo. |

### Hallazgos (14)

#### 1. [ALTA] Servidor local `127.0.0.1:4790` sin autenticación ni validación de origen/método HTTP (exfiltración de Health Connect/WhatsApp y control local o vía navegador)
- **Archivo:línea**: [BalanceServer.kt:46-50](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L46-L50), [BalanceServer.kt:94-119](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L94-L119) y [VoiceNotes.kt:248-249](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L248-L249)
- **Qué pasa**: `VoiceNoteListener.onListenerConnected()` mantiene `BalanceServer` activo casi 24/7 en `127.0.0.1:4790` sin token, sin validar `Host`/`Origin` y sin comprobar el método HTTP. Cualquier app instalada en el teléfono con permiso `INTERNET` puede leer datos sensibles sin tener sus permisos: `/rodadas` expone el historial de rodadas de Health Connect (y `?forzar=1` salta el límite de 45 s), `/nota` revela el nombre del último remitente de WhatsApp (`from`), su hora (`ts`) y si traes audífonos, y `/saldo` expone el saldo de Tarjeta MI. Además, cualquier app —o una página web abierta en Chrome mediante `<img src="http://127.0.0.1:4790/...">` o `fetch(..., {mode:'no-cors'})`— puede disparar acciones con `GET` (`/nota/repetir` reproduce la última nota incluso con VoiceNotes apagado, `/nota/activar?on=0`, `/pila?reloj=0`) o sobrescribir `/lugares` y `/bici` con `POST`. Por último, cada conexión crea un hilo sin límite y lee encabezados sin tope de líneas/tamaño (riesgo de DoS/OOM local).
- **Por qué**:
```kotlin
while (true) {
    val s = server.accept()
    thread(isDaemon = true) { serve(s) }
}
// ...
val path = first.split(' ').getOrNull(1).orEmpty()
val (code, body) = when {
    path.startsWith("/rodadas") -> 200 to rides(path.contains("forzar=1"))
    path.startsWith("/nota") -> 200 to nota(path)
    path.startsWith("/lugares") && reqBody.isNotEmpty() -> 200 to ...
```
- **Mitigación proporcionada**: Exigir un secreto compartido en una cabecera (p. ej. `X-JJAS-Token`) enviado desde la app de Zepp, exigir `POST` para todo endpoint que modifique estado o dispare acciones, rechazar peticiones con cabecera `Origin` o con `Host` distinto de `127.0.0.1:4790`, usar un `ExecutorService` fijo (p. ej. 4 hilos) y acotar el máximo de encabezados leídos.

#### 2. [ALTA] Inyección de HTML/JavaScript (XSS almacenado) en el WebView de `MapActivity` vía `bindTooltip`
- **Archivo:línea**: [MapActivity.kt:66-68](../../phone/app/src/main/java/com/jjas/tools/phone/watch/MapActivity.kt#L66-L68) y [WatchState.kt:48-50](../../phone/app/src/main/java/com/jjas/tools/phone/watch/WatchState.kt#L48-L50)
- **Qué pasa**: Aunque `card(p)` construye el popup de forma segura con `textContent`, `.bindTooltip(p.n, {permanent: true, ...})` pasa el nombre del lugar como `string` a Leaflet 1.9.4, que internamente lo inserta mediante `innerHTML` apenas carga el mapa. Combinado con el endpoint `POST /lugares` sin autenticación, cualquier app o sitio web local puede inyectar un nombre de ≤ 30 caracteres (p. ej. `<svg/onload=import('//a.co')>`) que ejecuta JavaScript arbitrario dentro de `MapActivity` al abrir «Ver en el mapa», pudiendo leer la variable global `P` (coordenadas GPS exactas de Bici, Carro, Casa Koala, Trabajo) y exfiltrarlas por HTTPS.
- **Por qué**:
```javascript
P.forEach(p => {
  L.circleMarker([p.lat, p.lon], {radius: 11, color: '#062e6f', weight: 3, fillColor: '#a8c7fa', fillOpacity: 1}).addTo(m)
    .bindTooltip(p.n, {permanent: true, direction: 'top', offset: [0, -10]}).bindPopup(card(p));
```
- **Mitigación proporcionada**: Pasar un nodo DOM seguro (`el('span', p.n)`) a `.bindTooltip(...)` igual que en `card(p)`, validar/filtrar caracteres `<` y `>` en `WatchState.savePlaces()`, y añadir `shouldInterceptRequest` en `MapActivity` para permitir únicamente peticiones hacia `https://tile.openstreetmap.org/`.

#### 3. [ALTA] Reproducción en altavoz Bluetooth o estéreo del auto de notas de voz de WhatsApp, avisos bancarios y resumen financiero
- **Archivo:línea**: [VoiceNotes.kt:66-73](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L66-L73) (usado por [BankNotes.kt:56](../../phone/app/src/main/java/com/jjas/tools/phone/voice/BankNotes.kt#L56) y [Brief.kt:156](../../phone/app/src/main/java/com/jjas/tools/phone/brief/Brief.kt#L156))
- **Qué pasa**: `VoiceNotes.headphones()` comenta que bocinas y autos no cuentan, pero incluye `AudioDeviceInfo.TYPE_BLUETOOTH_A2DP`, que en Android abarca **bocinas Bluetooth y estéreos de auto** por igual. Si conectas el teléfono a una bocina Bluetooth o al estéreo de un auto con acompañantes, se reproducirán en voz alta notas de voz privadas de WhatsApp, montos de compras/depósitos bancarios y el resumen de agenda y gastos.
- **Por qué**:
```kotlin
val ok = setOf(
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET,
)
return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in ok }
```
- **Mitigación proporcionada**: Para salidas `TYPE_BLUETOOTH_A2DP`, verificar la clase del dispositivo vinculado (`BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET` o `AUDIO_VIDEO_HEADPHONES`, rechazando `LOUDSPEAKER` y `CAR_AUDIO`) o mantener una lista explícita de nombres/MAC de tus audífonos permitidos en Ajustes (y ante duda, no reproducir).

#### 4. [ALTA] Captura silenciosa del texto crudo de notificaciones bancarias en SQLite incluso con el interruptor apagado y contradiciendo lo indicado en Ajustes
- **Archivo:línea**: [BankNotes.kt:45-56](../../phone/app/src/main/java/com/jjas/tools/phone/voice/BankNotes.kt#L45-L56), [MoneyDb.kt:40-43](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyDb.kt#L40-L43), [MoneyDb.kt:149-154](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyDb.kt#L149-L154) y [HomeScreen.kt:238-242](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L238-L242)
- **Qué pasa**: En Ajustes, la tarjeta «Movimientos del banco» afirma *"Solo se guarda el total gastado del día"* y ofrece un interruptor. Sin embargo, `BankNotes.onPosted()` ejecuta `Brief.onBank()` y `MoneyDb.capture()` **antes** de comprobar `if (!enabled) return`: apagar el interruptor solo silencia la lectura en voz alta, pero sigue capturando y guardando cada aviso bancario. Además, `MoneyDb.capture()` almacena en `aldia.db` (tabla `pending`, SQLite sin cifrar y sin expiración) el texto crudo sin censurar (`"$title. $text".take(200)`), conservando dígitos de terminación de tarjeta (`**1234`, `terminación 1234`) que `BankNotes.spoken()` sí eliminaba. Por otro lado, la lista `CODE` (`BankNotes.kt:62`) no incluye términos como `cvv`, `pin` o `autoriza` (un aviso 3DS con `$` y `compra` podría leerse y guardarse).
- **Por qué**:
```kotlin
val say = spoken(bank, title, text) ?: return
runCatching { com.jjas.tools.phone.brief.Brief.onBank(ctx, pkg, title, text, now) }
com.jjas.tools.phone.money.MoneyDb.capture(ctx, pkg, bank, title, text, now)
if (!enabled) return
```
- **Mitigación proporcionada**: Respetar el interruptor (o separar «Leer en audífonos» de «Capturar para Dinero»), corregir el aviso en `HomeScreen.kt`, enmascarar terminaciones de tarjeta y referencias antes de guardar `pending.text`, purgar registros de `pending` con más de N días y ampliar `CODE` (`cvv`, `pin`, `autoriza`, `3d`).

#### 5. [ALTA] Bloqueadores críticos si se publica en Google Play (`MANAGE_EXTERNAL_STORAGE`, Health Connect sin pantalla de rationale, NotificationListener y APIs ocultas de Bluetooth)
- **Archivo:línea**: [AndroidManifest.xml:8-32](../../phone/app/src/main/AndroidManifest.xml#L8-L32), [AndroidManifest.xml:57-72](../../phone/app/src/main/AndroidManifest.xml#L57-L72) y [Brief.kt:112-120](../../phone/app/src/main/java/com/jjas/tools/phone/brief/Brief.kt#L112-L120)
- **Qué pasa**: Aunque para uso personal vía ADB funciona, subir la app a Google Play implicaría rechazo seguro por cuatro motivos: (1) `MANAGE_EXTERNAL_STORAGE` (acceso total a todos los archivos del dispositivo) solo está permitido para gestores de archivos/antivirus/respaldos, nunca para leer notas de voz de WhatsApp; (2) solicitar `READ_HEALTH_DATA_IN_BACKGROUND` junto con sueño, pasos, ejercicio y distancia exige aprobación de Health Connect y una pantalla real de política/explicación al recibir `ACTION_SHOW_PERMISSIONS_RATIONALE` / `VIEW_PERMISSION_USAGE` (hoy `MainActivity` abre `HomeScreen` sin mostrar ninguna política); (3) `VoiceNoteListener` declara el nombre *"Notas de voz en audífonos"* aunque también lee notificaciones de 12 apps bancarias; (4) `Brief.readEarBattery` usa reflexión sobre APIs no-SDK ocultas (`BluetoothDevice.isConnected` y `getBatteryLevel`), bloqueadas o marcadas en `targetSdk = 37`.
- **Por qué**:
```kotlin
val connected = runCatching { d.javaClass.getMethod("isConnected").invoke(d) as Boolean }.getOrDefault(false)
// ...
val lv = runCatching { d.javaClass.getMethod("getBatteryLevel").invoke(d) as Int }.getOrDefault(-1)
```
- **Mitigación proporcionada**: Mantener distribución personal fuera de Play Store; si algún día se publicara, retirar `MANAGE_EXTERNAL_STORAGE` y la reflexión Bluetooth, implementar una pantalla dedicada de política de privacidad/rationale al recibir los intents de Health Connect, y declarar de forma transparente el alcance de `NotificationListenerService`.

#### 6. [MEDIA] Fuga de hilos en ubicación, recarga completa en cada cambio de pestaña y llamada AQI desperdiciada de noche en `Brief`
- **Archivo:línea**: [Brief.kt:329-337](../../phone/app/src/main/java/com/jjas/tools/phone/brief/Brief.kt#L329-L337), [Brief.kt:351-357](../../phone/app/src/main/java/com/jjas/tools/phone/brief/Brief.kt#L351-L357), [Brief.kt:387-391](../../phone/app/src/main/java/com/jjas/tools/phone/brief/Brief.kt#L387-L391), [HomeScreen.kt:64-66](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L64-L66) y [TodayActivity.kt:89-93](../../phone/app/src/main/java/com/jjas/tools/phone/brief/TodayActivity.kt#L89-L93)
- **Qué pasa**: Hay cuatro fugas de batería/recursos en «Hoy» y el resumen: (1) `place()` crea `Executors.newSingleThreadExecutor()` cada vez que la última ubicación tiene > 3 h y nunca llama `shutdown()`, filtrando un hilo activo en cada ejecución, además de poder activar `GPS_PROVIDER` hasta 8 s solo para redondear a ~10 km; (2) `TodayScreen` se destruye al cambiar de pestaña en `HomeScreen` y no tiene caché: volver a «Hoy» repite 2 peticiones HTTPS a Open-Meteo, 4 consultas a Health Connect, lectura de calendario y reflexión Bluetooth; (3) con `night = true`, `weather()` hace la petición HTTPS a `air-quality-api.open-meteo.com` y después descarta el valor (`if (night) null else aqi`); (4) `BriefWorker` corre sin comprobar conectividad (en modo avión espera timeouts de ubicación y red).
- **Por qué**:
```kotlin
lm.getCurrentLocation(prov, cancel, java.util.concurrent.Executors.newSingleThreadExecutor()) { l -> if (l != null) best = l; latch.countDown() }
// ...
val aqi = runCatching { get("https://air-quality-api.open-meteo.com/...") ... }.getOrNull()
return Weather(..., if (night) null else aqi)
```
- **Mitigación proporcionada**: Usar `ctx.mainExecutor` (o cerrar el executor en `finally`), quitar `GPS_PROVIDER` del fallback de clima aproximado, pedir `aqi` solo cuando `!night`, y cachear `BriefData` en `Brief` (p. ej. 15–30 min, invalidado con el botón `↻`).

#### 7. [MEDIA] Carátula del reloj mantiene `MINUTEEND` y `Battery.CHANGE` activos con pantalla apagada/AOD (1,440 despertares/día) y fuga de listeners en `lowSwitches`
- **Archivo:línea**: [index.js:53](../../zepp/caratula/watchface/index.js#L53), [index.js:125-133](../../zepp/caratula/watchface/index.js#L125-L133) y [index.js:249-273](../../zepp/caratula/watchface/index.js#L249-L273)
- **Qué pasa**: Aunque la carátula registra `WIDGET_DELEGATE` (`resume_call`/`pause_call`) y `DAYCHANGE`, nunca desuscribe `TIME.MINUTEEND` ni `BATTERY.CHANGE` al apagarse la pantalla (`pause_call`). Esto despierta el motor JS del reloj cada minuto las 24 horas (1,440 veces/día) para correr `updateDay(new Date())`, y también en cada bajada de 1 % de pila aunque la pantalla esté apagada. Además, `lowSwitches` es un arreglo a nivel de módulo que nunca se limpia: si `build()` vuelve a ejecutarse en el mismo módulo JS (p. ej. tras editar complicaciones), acumula callbacks obsoletos apuntando a widgets ya destruidos.
- **Por qué**:
```javascript
this.onMinute = () => { if (this.awake) update(); else updateDay(new Date()) } // apagada: solo revisa el día
this.onDay = () => updateDay(new Date())
this.T.addEventListener(this.T.event.MINUTEEND, this.onMinute)
if (this.T.event.DAYCHANGE != null) this.T.addEventListener(this.T.event.DAYCHANGE, this.onDay)
```
- **Mitigación proporcionada**: Limpiar `lowSwitches.length = 0` al inicio de `build()` (o moverlo a `this.lowSwitches`), y en `pause_call` desregistrar `MINUTEEND` (cuando `DAYCHANGE` esté soportado) y `BATTERY.CHANGE`, volviendo a suscribirlos y actualizar en `resume_call`.

#### 8. [MEDIA] Manejo del respaldo `.mmbackup`: carga duplicada en RAM, descompresión sin límite (zip bomb) y posible fuga en `cacheDir`
- **Archivo:línea**: [MyFinanceImport.kt:41-55](../../phone/app/src/main/java/com/jjas/tools/phone/money/MyFinanceImport.kt#L41-L55), [MoneyDb.kt:177-191](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyDb.kt#L177-L191) y [MoneyScreen.kt:336](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt#L336)
- **Qué pasa**: El selector abre `*/*`. `extractDb()` carga el archivo entero en memoria con `input.readBytes()` y lo duplica con `bytes.copyOfRange(...)` (2× el tamaño en heap → `OutOfMemoryError` si se elige un archivo grande), y luego descomprime `MyFinance.db` con `s.copyTo(it)` sin tope de bytes (vulnerable a zip bomb / agotamiento de almacenamiento). Si el proceso muere por OOM o cierre forzado antes del `finally`, la copia sin cifrar de `MyFinance.db` con todo el historial financiero queda abandonada en `cacheDir/import`.
- **Por qué**:
```kotlin
val bytes = input.readBytes()
// ...
val zip = File(dir, "respaldo.zip").apply { writeBytes(bytes.copyOfRange(start, bytes.size)) }
// ...
z.getInputStream(e).use { s -> out.outputStream().use { s.copyTo(it) } }
```
- **Mitigación proporcionada**: Leer por streaming con un límite máximo (p. ej. 25 MB) buscando la firma `PK\x03\x04` en los primeros KB, limitar la extracción de `MyFinance.db` (p. ej. 50 MB) con un contador al copiar, y borrar `File(ctx.cacheDir, "import")` también al arrancar la app.

#### 9. [MEDIA] Coordenadas enviadas a Open-Meteo aun con `ACCESS_COARSE_LOCATION` denegado o revocado
- **Archivo:línea**: [Brief.kt:341-365](../../phone/app/src/main/java/com/jjas/tools/phone/brief/Brief.kt#L341-L365)
- **Qué pasa**: Si el usuario no concede o revoca `ACCESS_COARSE_LOCATION`, `Brief.place()` sigue enviando su ubicación aproximada (0.1°) a `api.open-meteo.com` y `air-quality-api.open-meteo.com` usando la última posición guardada `"at"` en SharedPreferences o el primer lugar sincronizado desde el reloj (`WatchState.places`, p. ej. Casa Koala o Trabajo). Además, `s[0].toDouble()` en la línea 363 no usa `toDoubleOrNull()`.
- **Por qué**:
```kotlin
p.getString("at", null)?.split(',')?.let { s -> s.getOrNull(1)?.toDoubleOrNull()?.let { return s[0].toDouble() to it } }
return com.jjas.tools.phone.watch.WatchState.places.value.firstOrNull()?.let { r(it.lat) to r(it.lon) }
```
- **Mitigación proporcionada**: Si `ACCESS_COARSE_LOCATION` no está concedido, no reutilizar ubicaciones previas ni lugares del reloj para peticiones de red (borrar `"at"` al detectar permiso revocado, o pedir consentimiento explícito para fijar una ciudad manual).

#### 10. [MEDIA] `allowBackup="false"` no impide migración D2D en `targetSdk = 37` y notificaciones con datos financieros en claro hacia pantalla bloqueada/Zepp
- **Archivo:línea**: [AndroidManifest.xml:38-44](../../phone/app/src/main/AndroidManifest.xml#L38-L44), [build.gradle.kts:15](../../phone/app/build.gradle.kts#L15) y [Brief.kt:367-382](../../phone/app/src/main/java/com/jjas/tools/phone/brief/Brief.kt#L367-L382)
- **Qué pasa**: En apps con `targetSdk >= 31` (`targetSdk = 37`), `android:allowBackup="false"` bloquea respaldos en la nube pero **no** bloquea transferencias dispositivo-a-dispositivo (D2D), permitiendo copiar `aldia.db` (historial financiero y avisos bancarios) y `shared_prefs` (coordenadas GPS, resúmenes, remitente de WhatsApp) al migrar equipo. Asimismo, `Brief.notify()` publica gastos diarios, agenda, sueño y saldo MI sin `publicVersion` redactada para pantalla bloqueada, y si las notificaciones de Al Día se espejan al reloj mediante la app de terceros Zepp, ese texto sale del entorno aislado de la app hacia Zepp.
- **Por qué**:
```xml
<application
    android:allowBackup="false"
    ... >
```
- **Mitigación proporcionada**: Definir `android:dataExtractionRules="@xml/data_extraction_rules"` excluyendo explícitamente `aldia.db` y `shared_prefs` de `cloud-backup` (y de `device-transfer` si prefieres migración manual), y configurar `NotificationCompat.VISIBILITY_PRIVATE` con `setPublicVersion(...)` genérico en `Brief.notify()`.

#### 11. [MEDIA] NFC Reader Mode encendido en las 4 pestañas y volcado hexadecimal de tarjetas a `logcat` al fallar la lectura rápida
- **Archivo:línea**: [MainActivity.kt:44-55](../../phone/app/src/main/java/com/jjas/tools/phone/MainActivity.kt#L44-L55), [MiCardProbe.kt:40-43](../../phone/app/src/main/java/com/jjas/tools/phone/metro/MiCardProbe.kt#L40-L43), [MiCardProbe.kt:211-217](../../phone/app/src/main/java/com/jjas/tools/phone/metro/MiCardProbe.kt#L211-L217) y [build.gradle.kts:23-29](../../phone/app/build.gradle.kts#L23-L29)
- **Qué pasa**: `MainActivity.onResume()` activa el lector NFC en toda la app, incluso al pasar minutos usando «Hoy» o «Dinero» (consumo innecesario del campo NFC). Además, si otra tarjeta contactless (p. ej. bancaria o de transporte en una funda/cartera) roza el teléfono mientras usas «Dinero», `quickBalance()` falla y `MiCardProbe.onTag()` registra en `Log.i` (`logcat`) el escaneo completo incluyendo AIDs, saldos y volcados hexadecimales de registros SFI 1..31; la configuración `release` no elimina logs del paquete `com.jjas.tools.phone`.
- **Por qué**:
```kotlin
if (cents == null) {
    Log.i(TAG, runCatching { probe(tag) }.getOrElse { "Error al leer: ${it.message}" })
```
- **Mitigación proporcionada**: Activar `enableReaderMode` únicamente cuando la pestaña activa sea «Movilidad» (o bajo demanda), y limitar `probe(tag)` en `logcat` a compilaciones `BuildConfig.DEBUG` sin volcar registros hexadecimales completos.

#### 12. [MEDIA] Consumo de fondo en teléfono (`RideWorker` cada hora) y en reloj (`app-service/battery.js`, `fetchPhone` sin enfriamiento y GPS sin timeout en `page/place.js`)
- **Archivo:línea**: [RideSync.kt:98-102](../../phone/app/src/main/java/com/jjas/tools/phone/rides/RideSync.kt#L98-L102), [RideSync.kt:129-135](../../phone/app/src/main/java/com/jjas/tools/phone/rides/RideSync.kt#L129-L135), [battery.js:13-27](../../zepp/jjas-tools/app-service/battery.js#L13-L27), [index.js:19-29](../../zepp/jjas-tools/page/index.js#L19-L29) y [place.js:29-33](../../zepp/jjas-tools/page/place.js#L29-L33)
- **Qué pasa**: (1) En el teléfono, `RideWorker` corre cada 1 hora las 24 h (incluso de madrugada) consultando Health Connect; y si una sesión de bici tiene `km == 0.0`, re-ejecuta `hc.aggregate` cada hora durante 48 h. (2) En el reloj, `app-service/battery.js` permanece residente y escribe a flash (`LocalStorage`) en cada bajada de 1 % porque `st.last` cambia siempre (100 escrituras/ciclo). (3) `page/index.js` dispara `fetchPhone()` (enlace BLE + HTTP) en cada `onResume()` sin enfriamiento, volviendo a consultar al teléfono cada vez que regresas de cualquier pantalla. (4) En `page/place.js`, GPS y brújula corren sin límite de tiempo mientras la pantalla esté abierta (con `brightTime: 120000` ms) y al llegar (`d <= ARRIVED_M`) apaga la brújula pero deja encendido el GPS.
- **Por qué**:
```javascript
// page/index.js
onResume() { if (this.s && !this.sorting) { this.draw(); this.fetchPhone() } },
// app-service/battery.js
if (JSON.stringify(st) !== JSON.stringify(before)) ls.setItem('charge', JSON.stringify(st))
```
- **Mitigación proporcionada**: Espaciar `RideWorker` a 3–4 h (o evitar madrugada), agregar enfriamiento de 2–5 min a `fetchPhone()` en `page/index.js`, poner un timeout al GPS y detenerlo al llegar en `page/place.js`, y persistir `charge` en `app-service/battery.js` solo en cambios relevantes (inicio/fin de carga o saltos ≥ 5 %).

#### 13. [BAJA] Envíos residuales a Google Play Services Wearable (saldo MI y tema) sin reloj Wear OS y consultas de tiles OSM con área exacta de lugares guardados
- **Archivo:línea**: [MiCardProbe.kt:78-91](../../phone/app/src/main/java/com/jjas/tools/phone/metro/MiCardProbe.kt#L78-L91), [ThemeSync.kt:31-32](../../phone/app/src/main/java/com/jjas/tools/phone/ui/theme/ThemeSync.kt#L31-L32) y [MapActivity.kt:27,64](../../phone/app/src/main/java/com/jjas/tools/phone/watch/MapActivity.kt#L27-L64)
- **Qué pasa**: Al leer la Tarjeta MI o al iniciar la app, se sigue escribiendo en `Wearable.getDataClient(ctx).putDataItem(...)`, despertando Google Play Services Wearable y enviando el saldo MI + timestamp a la capa de datos de Google aunque el reloj actual sea un Amazfit (Zepp OS). Por otro lado, al abrir «Ver en el mapa», las peticiones a `tile.openstreetmap.org` hasta zoom 17 revelan a los servidores de OSM (junto con tu IP y el User-Agent `JJASTools/1.0`) la cuadrícula (~150 m) donde están tus lugares guardados (Casa Koala, Trabajo, Bici).
- **Por qué**:
```kotlin
Wearable.getDataClient(ctx).putDataItem(req)
```
- **Mitigación proporcionada**: Retirar `play-services-wearable`, `ThemeSync`, `sendToWatch` y `RideAskService` si ya no usas Galaxy Watch/Wear OS; en `MapActivity`, el envío de tiles a OSM es inherente a mapas en línea (reducir `maxZoom` o usar mapas offline solo si requieres mayor privacidad geográfica).

#### 14. [BAJA] `TextToSpeech` mantenido enlazado indefinidamente en el proceso residente y `Log.i` de diagnóstico en WhatsApp activo en release
- **Archivo:línea**: [VoiceNotes.kt:194-214](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L194-L214) y [VoiceNotes.kt:284-286](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L284-L286)
- **Qué pasa**: `VoiceNotes.tts` se inicializa una vez y nunca se libera (`shutdown()`), manteniendo la conexión binder con el motor TTS del sistema mientras viva `VoiceNoteListener` (y si el usuario tiene seleccionada una voz en red en Android, el texto de avisos bancarios/resúmenes saldría al proveedor TTS). Además, `VoiceNoteListener` registra en `logcat` la forma censurada de cualquier mensaje de WhatsApp que contenga «voz»/«voice» también en builds release.
- **Por qué**:
```kotlin
tts = TextToSpeech(ctx.applicationContext) { st -> ... }
// ...
if (clean.contains("voz", true) || clean.contains("voice", true))
    Log.i("VoiceNotes", "no parece nota de voz: " + ...)
```
- **Mitigación proporcionada**: Liberar `tts` tras un periodo de inactividad (p. ej. 2 min) y en `onListenerDisconnected()`, preferir voces locales offline (`Voice.isNetworkConnectionRequired == false`), y condicionar el `Log.i` de diagnóstico a `BuildConfig.DEBUG`.

---

### Lo que está bien
- **Sin inyección SQL ni Zip Slip**: `MoneyDb.kt` usa exclusivamente `ContentValues` y placeholders `?`; `MyFinanceImport.kt` ejecuta consultas SQL constantes y extrae únicamente la entrada exacta `"MyFinance.db"`.
- **Arquitectura local y mínima superficie externa**: Dinero (`aldia.db`), notas de voz y salud no se suben a servidores propios ni usan SDKs de analítica/publicidad; Open-Meteo recibe coordenadas redondeadas a `0.1°` (~10 km) por HTTPS; Leaflet 1.9.4 está empaquetado localmente sin CDN externo; `MapActivity` desactiva `allowFileAccess` y `allowContentAccess` y restringe la navegación a Google Maps.
- **Buen cuidado con logs en dinero y WhatsApp**: Ni `BankNotes.kt`, ni `MoneyDb.kt`, ni `Brief.kt` escriben montos, comercios o contenido bancario en `logcat`, y el diagnóstico de WhatsApp reemplaza letras y dígitos antes de registrar.
- **Widget `app-widget/pilas.js` y sensores acotados en varias pantallas del reloj**: `pilas.js` no usa red ni temporizadores (solo lee `Battery` y `LocalStorage` al mostrarse); `page/bike.js` y `page/places.js` apagan el GPS automáticamente a los 90 s y limpian sensores en `onPause`/`onDestroy`; `page/koala.js` aplica backoff y se pausa tras 10 min sin tocar; `utils/phone.js` evita envíos repetidos de `/bici` cuando no hay cambios.
- **Alarmas inexactas y restricciones básicas en Android**: `Brief.schedule` usa `setAndAllowWhileIdle` sin requerir `SCHEDULE_EXACT_ALARM`, y `RideSync` usa `setRequiresBatteryNotLow(true)` y evita re-agregar sesiones conocidas con distancia válida.
