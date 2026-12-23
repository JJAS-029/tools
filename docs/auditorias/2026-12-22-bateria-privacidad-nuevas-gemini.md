# Auditoría de batería y privacidad (Gemini, solo lectura) — 2026-12-22

Revisó parte del código antes de los arreglos de usabilidad (p. ej. «Repetir» ya revisaba los audífonos). Lo que se aplicó está en el commit que agrega este archivo.

Auditoría de **batería** (reloj y teléfono) y **privacidad/seguridad** sobre los 17 archivos revisados, ordenada de mayor a menor gravedad.

---

### Hallazgos (12)

#### 1. [ALTA] XSS almacenado + lanzamiento abierto de `Intent` en `MapActivity` (encadenable desde `POST /lugares`)
- **Archivo:línea**: [MapActivity.kt:24-30](../../phone/app/src/main/java/com/jjas/tools/phone/watch/MapActivity.kt#L24-L30), [MapActivity.kt:41](../../phone/app/src/main/java/com/jjas/tools/phone/watch/MapActivity.kt#L41), [MapActivity.kt:48](../../phone/app/src/main/java/com/jjas/tools/phone/watch/MapActivity.kt#L48) (encadenado con [BalanceServer.kt:108](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L108) y [WatchState.kt:42-46](../../phone/app/src/main/java/com/jjas/tools/phone/watch/WatchState.kt#L42-L46))
- **Qué pasa**: El nombre de cada lugar (`p.n`) se inyecta como HTML crudo en el popup de Leaflet dentro de un `WebView` con JavaScript activado, y `shouldOverrideUrlLoading` abre cualquier URL o esquema (`tel:`, `sms:`, `content:`, deep links) mediante `ACTION_VIEW` sin filtrar. Si cualquier app local con permiso `INTERNET` envía un `POST /lugares` malicioso, al abrir el mapa se ejecuta JS arbitrario y puede disparar intents del sistema.
- **Por qué**:
  ```kotlin
  // MapActivity.kt:24-28
  web.settings.javaScriptEnabled = true
  web.webViewClient = object : android.webkit.WebViewClient() {
      override fun shouldOverrideUrlLoading(v: WebView, r: android.webkit.WebResourceRequest): Boolean {
          runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, r.url)) }
          return true
      }
  }
  ```
  ```js
  // MapActivity.kt:48
  L.marker([p.lat, p.lon]).addTo(m).bindPopup('<b>' + p.n + '</b><br>' + ago(p.ts) + '<br><a class="b" href="' + go + '">Cómo llegar</a>');
  ```
- **Mitigación proporcionada**: Construir el popup con nodos DOM (`document.createElement` + `textContent`) sin concatenar HTML; en `shouldOverrideUrlLoading`, aceptar solo `https://www.google.com/maps/...` (o `geo:`); desactivar explícitamente `web.settings.allowContentAccess = false` y `allowFileAccess = false`; validar en `WatchState.savePlaces` longitud de `name` y que `lat`/`lon` estén en rangos finitos (`-90..90`, `-180..180`).

---

#### 2. [ALTA] Servidor local `127.0.0.1:4790` sin autenticación, con `Access-Control-Allow-Origin: *` y mutaciones por `GET`
- **Archivo:línea**: [BalanceServer.kt:49-50](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L49-L50), [BalanceServer.kt:75-84](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L75-L84), [BalanceServer.kt:92](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L92), [BalanceServer.kt:101-117](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L101-L117) (clientes en [phone.js:12-16](../../zepp/jjas-tools/utils/phone.js#L12-L16) y [voice.js:22, 50-54](../../zepp/jjas-tools/page/voice.js#L22-L54))
- **Qué pasa**: Cualquier app instalada con permiso `INTERNET` —y cualquier pestaña del navegador que pueda alcanzar `127.0.0.1` gracias a `Access-Control-Allow-Origin: *`— puede leer tu saldo de Tarjeta MI (`/saldo`), tus rodadas (`/rodadas`), quién envió tu última nota de voz y cuándo (`/nota`), sobrescribir tus lugares y batería de bici (`POST /lugares`, `POST /bici` hasta 200 KB sin validar) y ejecutar acciones con un simple `GET` (`/nota/repetir`, `/nota/detener`, `/nota/activar`). Además, no valida el verbo HTTP y crea hilos/lee cabeceras sin límite.
- **Por qué**:
  ```kotlin
  // BalanceServer.kt:101-116
  val path = first.split(' ').getOrNull(1).orEmpty()
  val (code, body) = when {
      ...
      path.startsWith("/nota") -> 200 to nota(path)
      path.startsWith("/lugares") && reqBody.isNotEmpty() -> ...
  }
  ...
  "Content-Length: ${bytes.size}\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n"
  ```
- **Mitigación proporcionada**: Eliminar la cabecera `Access-Control-Allow-Origin: *` (el cliente de Zepp no es un navegador); exigir un secreto compartido en cabecera (p. ej. `X-JJAS-Token`, no en la URL para no imprimirlo en el `Log.i` de la línea 100); comprobar el método HTTP (`POST` para `/lugares`, `/bici` y mutaciones `/nota/*`); limitar concurrencia con un `ExecutorService` pequeño (p. ej. 4 hilos) y tope de cabeceras (p. ej. máx. 32).

---

#### 3. [ALTA] Reproducción involuntaria de notas de voz privadas de WhatsApp en altavoz, bocina Bluetooth o estéreo del coche
- **Archivo:línea**: [VoiceNotes.kt:66-74](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L66-L74), [VoiceNotes.kt:98-105](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L98-L105), [VoiceNotes.kt:114-120](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L114-L120), [VoiceNotes.kt:130-152](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L130-L152)
- **Qué pasa**: A pesar del comentario que garantiza que nunca sonarán en altavoz ni en el coche, existen tres huecos de privacidad:
  1. `replay()` (botón «Repetir última» del reloj o `GET /nota/repetir`) **no comprueba `headphones(ctx)`**, así que reproduce la nota por el altavoz del teléfono.
  2. `headphones(ctx)` acepta `TYPE_BLUETOOTH_A2DP`, que en Android cubre también **bocinas Bluetooth y estéreos de auto** (no solo audífonos).
  3. No vuelve a comprobar si sigues con audífonos tras los hasta 9 s de reintentos ni si estás en una llamada (`AudioManager.mode`).
- **Por qué**:
  ```kotlin
  // VoiceNotes.kt:66-71
  /** Bluetooth or wired headphones right now (a speaker or the car don't count). */
  fun headphones(ctx: Context): Boolean {
      ...
      val ok = setOf(
          AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, ...
  ```
  ```kotlin
  // VoiceNotes.kt:114-120
  fun replay(): Boolean {
      val ctx = app ?: return false
      val f = File(lastFile)
      if (lastFile.isEmpty() || !f.exists()) return false
      main.post { play(ctx, f, lastFrom) }
      return true
  }
  ```
- **Mitigación proporcionada**: Mover la comprobación de `headphones(ctx)` y `am.mode == AudioManager.MODE_NORMAL` directamente al inicio de `play()` (protege `replay()` y desconexiones durante el retry). Para evitar que suene en bocinas/auto A2DP, permitir en ajustes guardar una lista blanca de tus audífonos Bluetooth (`AudioDeviceInfo.productName` o `address`).

---

#### 4. [ALTA] Ejecución de JavaScript remoto sin SRI (`unpkg.com`) en un proceso con `MANAGE_EXTERNAL_STORAGE` y `NotificationListenerService`
- **Archivo:línea**: [MapActivity.kt:24](../../phone/app/src/main/java/com/jjas/tools/phone/watch/MapActivity.kt#L24), [MapActivity.kt:37-38](../../phone/app/src/main/java/com/jjas/tools/phone/watch/MapActivity.kt#L37-L38) y [AndroidManifest.xml:18, 76-84](../../phone/app/src/main/AndroidManifest.xml#L18-L84)
- **Qué pasa**: `MapActivity` carga y ejecuta `leaflet.js` en vivo desde un CDN externo (`unpkg.com`) sin atributo `integrity` (SRI), dentro de una app que posee permisos muy sensibles sobre todo el almacenamiento y sobre todas las notificaciones del dispositivo. Un compromiso de `unpkg.com` (o un ataque de red) podría ejecutar código en el `WebView`, robar las coordenadas inyectadas en `const P` o abusar de intents.
- **Por qué**:
  ```html
  <!-- MapActivity.kt:37-38 -->
  <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css">
  <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
  ```
- **Mitigación proporcionada**: Incluir `leaflet.min.js` y `leaflet.min.css` empaquetados en `app/src/main/assets/` y servirlos localmente (con `WebViewAssetLoader` o incrustados). Elimina por completo la dependencia externa, la superficie de supply-chain y el rastreo por `unpkg.com`.

---

#### 5. [ALTA] Permiso sobredimensionado `MANAGE_EXTERNAL_STORAGE` (lectura/escritura de todo el almacenamiento)
- **Archivo:línea**: [AndroidManifest.xml:18](../../phone/app/src/main/AndroidManifest.xml#L18), [VoiceNotes.kt:76, 83-92](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L76-L92)
- **Qué pasa**: Para leer únicamente archivos `.opus` recibidos de WhatsApp, la app pide acceso total de lectura y escritura a todos los archivos del almacenamiento compartido. Esto amplía innecesariamente el radio de impacto si ocurre cualquier vulnerabilidad en la app (como en el `WebView` o el servidor local).
- **Por qué**:
  ```xml
  <!-- AndroidManifest.xml:18 -->
  <uses-permission android:name="android.permission.MANAGE_EXTERNAL_STORAGE" />
  ```
  ```kotlin
  // VoiceNotes.kt:83-84
  private fun dir() = File(Environment.getExternalStorageDirectory(),
      "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes")
  ```
- **Mitigación proporcionada**: Probar primero si en tu S23 (Android 17) funciona `ACTION_OPEN_DOCUMENT_TREE` (SAF) apuntando solo a `Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes`, o `READ_MEDIA_AUDIO` consultando `MediaStore.Audio` por `RELATIVE_PATH`. Si Android 17 bloquea ambas vías y debes conservar `MANAGE_EXTERNAL_STORAGE`, empaqueta Leaflet en local y aísla `MapActivity` en un proceso separado (`android:process=":map"`).

---

#### 6. [MEDIA] Batería en el reloj (`page/place.js`): pantalla encendida 2 min sin restaurar, sensores activos al llegar y redibujado continuo en cada tick
- **Archivo:línea**: [place.js:20-26](../../zepp/jjas-tools/page/place.js#L20-L26), [place.js:28-37](../../zepp/jjas-tools/page/place.js#L28-L37), [place.js:43](../../zepp/jjas-tools/page/place.js#L43), [place.js:61-85](../../zepp/jjas-tools/page/place.js#L61-L85)
- **Qué pasa**: Al abrir un lugar se fuerza la pantalla encendida 120 s sin llamar a `resetPageBrightTime()` al salir; `build()` arranca GPS y brújula incluso si el lugar no está guardado; al llegar (`d <= ARRIVED_M`) ambos sensores siguen encendidos indefinidamente; y cada lectura de brújula o GPS dispara `update()` sin *throttle*, leyendo `store.places()`, recalculando trigonometría y reasignando `arrow.src('arrow.png')` y textos en cada muestra (incluso sin fix GPS).
- **Por qué**:
  ```js
  // place.js:20-26
  try { setPageBrightTime({ brightTime: 120000 }) } catch (e) { /* sin control de pantalla */ }
  this.draw()
  this.start()
  ...
  onPause() { this.stop() },
  onDestroy() { this.stop() },
  ```
  ```js
  // place.js:31-32, 62-75
  if (!this.stopGps) this.stopGps = startGps((fix) => { this.fix = fix; this.update() })
  if (!this.stopCompass) this.stopCompass = startCompass((h) => { this.heading = h; this.update() })
  ...
  if (d <= ARRIVED_M) { ... return } // no apaga sensores
  this.arrow.src('arrow.png') // reasignado en cada callback
  ```
- **Mitigación proporcionada**: Invocar `resetPageBrightTime()` en `onPause`/`onDestroy`; no iniciar sensores si `!isSaved(p)`; cachear el lugar destino en memoria en vez de llamar `store.places()` en cada tick; limitar `update()` (p. ej. cada 250–400 ms o cambios `>= 3°`) y actualizar `arrow.src` solo al cambiar de estado (`here` ↔ `arrow`); apagar brújula (y tras unos segundos el GPS) al llegar.

---

#### 7. [MEDIA] Batería y recursos en el teléfono (`VoiceNotes.kt`): proceso residente 24/7, `TextToSpeech` y foco de audio sin liberar y escaneo de disco en el hilo principal
- **Archivo:línea**: [AndroidManifest.xml:76-84](../../phone/app/src/main/AndroidManifest.xml#L76-L84), [VoiceNotes.kt:87-92](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L87-L92), [VoiceNotes.kt:100-106](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L100-L106), [VoiceNotes.kt:122-128](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L122-L128), [VoiceNotes.kt:135](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L135), [VoiceNotes.kt:155-170](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L155-L170)
- **Qué pasa**:
  1. `VoiceNoteListener` (`NotificationListenerService`) obliga a Android a mantener el proceso vivo 24/7 recibiendo por IPC cada notificación de todas las apps.
  2. `TextToSpeech` nunca ejecuta `shutdown()`, manteniendo un servicio IPC enlazado indefinidamente; si llegan dos eventos antes de `ttsReady`, se fuga la instancia previa. Igualmente, `play()` sobrescribe `focus` sin abandonar el `AudioFocusRequest` anterior.
  3. `attempt(0..6)` ejecuta `listFiles()` sobre carpetas de WhatsApp en `Looper.getMainLooper()` hasta 7 veces en 9 s, y `stop()` no cancela reintentos pendientes.
- **Por qué**:
  ```kotlin
  // VoiceNotes.kt:100-105
  fun attempt(n: Int) {
      val f = newest(postedAt - 90_000)
      ...
      if (n < 6) main.postDelayed({ attempt(n + 1) }, 1500) ...
  }
  main.post { attempt(0) }
  ```
  ```kotlin
  // VoiceNotes.kt:166-169
  tts = TextToSpeech(ctx.applicationContext) { st ->
      ttsReady = st == TextToSpeech.SUCCESS
      if (ttsReady) { tts?.language = Locale("es", "MX"); speak(ctx, text, then) } else then()
  }
  ```
- **Mitigación proporcionada**: Ejecutar `newest()` en un hilo de fondo (`Dispatchers.IO`); guardar un `Runnable`/token cancelable para abortar reintentos en `stop()`; llamar `release()` al inicio de `play()`; cerrar `tts?.shutdown(); tts = null; ttsReady = false` tras ~60 s sin reproducir nada (y evitar doble inicialización con una bandera `ttsInit`).

---

#### 8. [MEDIA] Detección frágil de notas de voz, posible audio equivocado y fuga de nombres de contactos en `logcat` y `/nota`
- **Archivo:línea**: [VoiceNotes.kt:101-103](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L101-L103), [VoiceNotes.kt:108-111](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L108-L111), [VoiceNotes.kt:187-189](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L187-L189), [VoiceNotes.kt:201-205](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L201-L205)
- **Qué pasa**: El filtro `text.contains("Mensaje de voz", true)` se activa con cualquier mensaje de texto normal que incluya esas palabras, disparando 7 escaneos de disco y pudiendo reproducir una nota anterior (de hasta 90 s atrás, incluso de otro chat o grupo). Además, la heurística `newest(postedAt - 90_000)` no distingue remitentes si llegan dos notas seguidas, `Log.i` escribe el nombre del contacto en `logcat` y `lastFrom`/`lastFile` quedan persistidos indefinidamente en `SharedPreferences` y expuestos en `/nota`.
- **Por qué**:
  ```kotlin
  // VoiceNotes.kt:202
  if (!(text.contains("Mensaje de voz", true) || text.contains("Voice message", true) || text.startsWith("🎤"))) return
  ```
  ```kotlin
  // VoiceNotes.kt:101-103
  val f = newest(postedAt - 90_000)
  ...
  else Log.i(TAG, "no encontré el audio de $from")
  ```
- **Mitigación proporcionada**: Usar coincidencia estricta al inicio (p. ej. `text.startsWith("🎤")` o regex `^(🎤\s*)?(Mensaje de voz|Voice message)(\s*\(\d+:\d+\))?$`), reducir la ventana a `postedAt - 15_000`, quitar `$from` de `Log.i` y expirar `lastFrom`/`lastFile` automáticamente tras unas horas.

---

#### 9. [MEDIA] Batería en el reloj (`page/places.js`): GPS encendido indefinidamente en la pantalla de lista sin *timeout*
- **Archivo:línea**: [places.js:17-31](../../zepp/jjas-tools/page/places.js#L17-L31)
- **Qué pasa**: Apenas abres `Lugares` (incluso si solo vas a consultar la lista o entrar a un lugar guardado), se enciende el GPS y permanece activo **sin tiempo límite** mientras la pantalla esté abierta. En interiores, el chip GPS trabaja a potencia máxima buscando satélites continuamente.
- **Por qué**:
  ```js
  // places.js:17-25
  this.start()
  ...
  start() {
    if (this.stopGps) return
    this.stopGps = startGps((fix) => { ... })
  }
  ```
- **Mitigación proporcionada**: Aplicar el mismo patrón de [bike.js:39-59](../../zepp/jjas-tools/page/bike.js#L39-L59): encender el GPS solo cuando toques para guardar un lugar (o al menos añadir un *timeout* de 60–90 s y apagarlo en cuanto obtenga un fix inicial).

---

#### 10. [MEDIA] Batería en el teléfono (`RideSync.kt`): `RideWorker` cada hora 24/7, arranca `BalanceServer` en segundo plano y re-agrega sesiones de 0 km
- **Archivo:línea**: [RideSync.kt:98-108](../../phone/app/src/main/java/com/jjas/tools/phone/rides/RideSync.kt#L98-L108), [RideSync.kt:128-133](../../phone/app/src/main/java/com/jjas/tools/phone/rides/RideSync.kt#L128-L133), [RideSync.kt:148-155](../../phone/app/src/main/java/com/jjas/tools/phone/rides/RideSync.kt#L148-L155)
- **Qué pasa**: El trabajo periódico despierta el proceso cada hora (incluyendo toda la madrugada), consulta Health Connect y levanta `BalanceServer` (dejando abierto el puerto `127.0.0.1:4790` en segundo plano). Además, cualquier rodada registrada con `0 km` (p. ej. fallo GPS o rodillo) incumple `k.km > 0` y vuelve a ejecutar `hc.aggregate(...)` cada hora durante 48 horas; y el JSON `known` se deserializa dos veces por ejecución (`old` y `before`).
- **Por qué**:
  ```kotlin
  // RideSync.kt:101, 130, 150
  old[s.metadata.id]?.let { k -> if (k.end == s.endTime.toEpochMilli() && k.km > 0) return@map k }
  ...
  PeriodicWorkRequestBuilder<RideWorker>(1, TimeUnit.HOURS)
  ...
  com.jjas.tools.phone.metro.BalanceServer.start(applicationContext)
  ```
- **Mitigación proporcionada**: Aumentar el intervalo a 3–4 horas (o saltarse 00:00–06:00), ya que el reloj sincroniza bajo demanda al abrir `Bici`; no re-agregar sesiones cuya `endTime` tenga más de 2 h aunque `km == 0.0`; reutilizar la lista deserializada en vez de leer `known` dos veces; y no iniciar `BalanceServer` desde el worker periódico si solo se revisa `WatchState.checkBike`.

---

#### 11. [MEDIA] Exposición de ubicación a terceros al abrir el mapa (`tile.openstreetmap.org`, `unpkg.com` y `google.com/maps`)
- **Archivo:línea**: [MapActivity.kt:37-38](../../phone/app/src/main/java/com/jjas/tools/phone/watch/MapActivity.kt#L37-L38), [MapActivity.kt:43](../../phone/app/src/main/java/com/jjas/tools/phone/watch/MapActivity.kt#L43), [MapActivity.kt:47](../../phone/app/src/main/java/com/jjas/tools/phone/watch/MapActivity.kt#L47), [MapActivity.kt:51](../../phone/app/src/main/java/com/jjas/tools/phone/watch/MapActivity.kt#L51)
- **Qué pasa**: Cada apertura de `MapActivity` solicita a los servidores de OpenStreetMap los *tiles* en zoom 17 alrededor de tus lugares guardados (revelando tu IP y la ubicación precisa de tu bici/auto/casa), consulta a `unpkg.com` (revelando horarios de uso) y usa el `User-Agent` genérico del `WebView`. Al pulsar «Cómo llegar», envía las coordenadas exactas a Google Maps.
- **Por qué**:
  ```js
  // MapActivity.kt:43, 47, 51
  L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {maxZoom: 19, attribution: '© OpenStreetMap'}).addTo(m);
  const go = 'https://www.google.com/maps/dir/?api=1&travelmode=walking&destination=' + p.lat + ',' + p.lon;
  if (b.length) m.fitBounds(b, {padding: [40, 40], maxZoom: 17});
  ```
- **Mitigación proporcionada**: Empaquetar Leaflet en `assets/` (elimina `unpkg.com`); fijar un `User-Agent` identificativo de la app y aprovechar caché HTTP del `WebView` para no pedir los mismos tiles repetidamente; opcionalmente, usar `geo:lat,lon?q=lat,lon(nombre)` para abrir tu app de mapas offline preferida (p. ej. Organic Maps / OsmAnd) sin pasar por Google ni OSM.

---

#### 12. [BAJA] Batería y escrituras a flash en el reloj: servicio `battery` escribe en cada 1 %, ventana 21–23 h puede omitirse y `POST /bici` redundante
- **Archivo:línea**: [app-service/battery.js:15-26](../../zepp/jjas-tools/app-service/battery.js#L15-L26), [utils/battery.js:24-29](../../zepp/jjas-tools/utils/battery.js#L24-L29), [utils/charge.js:26, 58-68](../../zepp/jjas-tools/utils/charge.js#L26-L68), [page/bike.js:35, 71-72, 135-136](../../zepp/jjas-tools/page/bike.js#L35-L136)
- **Qué pasa**:
  1. El servicio de fondo despierta y escribe en `LocalStorage` en cada cambio de 1 % (porque `st.last` siempre cambia), y `batteryLines()` vuelve a escribir en almacenamiento en cada `draw()`/`onResume()` del menú aunque el nivel no haya cambiado. Además, como el Bip Max descarga muy lento, si entre las 21:00 y 23:00 la pila no baja 1 %, `Battery.onChange` no se dispara y el aviso nocturno se pierde.
  2. En `page/bike.js`, cada apertura manda un `POST /bici` por BLE aunque no haya rodadas nuevas ni cambios locales, y `this.sendTimer` no se cancela en `onDestroy()`.
- **Por qué**:
  ```js
  // utils/battery.js:28-29
  const st = chargeStep(store.charge(), lv, now)
  store.setCharge(st)
  ```
  ```js
  // page/bike.js:71-72
  if (JSON.stringify(res.bike) !== JSON.stringify(cur)) store.setBike(res.bike) // no write when nothing changed
  sendBike(this) // se envía siempre
  ```
- **Mitigación proporcionada**: En `batteryLines()`, escribir `store.setCharge(st)` solo si el JSON cambió; en `app-service/battery.js`, reducir escrituras persistiendo solo al conectar/desconectar cargador o cada ~5 % y apoyarse en una alarma diaria a las 21:30 (`device:os.alarm` ya está declarado en [app.json:18](../../zepp/jjas-tools/app.json#L18)) para asegurar el aviso nocturno; en `page/bike.js`, enviar `sendBike(this)` solo cuando cambie el estado y limpiar `this.sendTimer` en `onDestroy()`.

---

### 3 cosas bien hechas

1. **Aislamiento de red local, sin backups en la nube y `MapActivity` privada**: `BalanceServer` enlaza exclusivamente a `127.0.0.1` ([BalanceServer.kt:47](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L47)) evitando exposición en Wi-Fi, `android:allowBackup="false"` ([AndroidManifest.xml:28](../../phone/app/src/main/AndroidManifest.xml#L28)) impide subir tus coordenadas, saldo y metadatos de notas de voz a Google Drive, y `MapActivity` está marcada `android:exported="false"` ([AndroidManifest.xml:73](../../phone/app/src/main/AndroidManifest.xml#L73)).
2. **Buena disciplina base con sensores en el reloj**: [gps.js:20, 33, 37](../../zepp/jjas-tools/utils/gps.js#L20-L37) encapsula un apagado limpio (`offChange` + `stop`) y configura `FREQ_MODE_LOW` en la brújula; todas las páginas detienen los sensores en `onPause`/`onDestroy`; y `park()` en [bike.js:39-59](../../zepp/jjas-tools/page/bike.js#L39-L59) combina apagado inmediato al primer fix con un límite de 90 s.
3. **Consultas acotadas a Health Connect y descarte temprano en `VoiceNoteListener`**: `RideSync` restringe la ventana de lectura a 2 días ([RideSync.kt:95](../../phone/app/src/main/java/com/jjas/tools/phone/rides/RideSync.kt#L95)), exige `setRequiresBatteryNotLow(true)` ([RideSync.kt:131](../../phone/app/src/main/java/com/jjas/tools/phone/rides/RideSync.kt#L131)) y aplica *throttling* de 45 s con *timeout* de 8 s en `/rodadas` ([BalanceServer.kt:64-68](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L64-L68)); mientras `VoiceNoteListener` ignora de entrada toda app ajena a WhatsApp/WhatsApp Business y las notificaciones resumen de grupo ([VoiceNotes.kt:197-199](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L197-L199)).
