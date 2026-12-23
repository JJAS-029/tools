# Auditoría de usabilidad (Gemini, solo lectura) — 2026-12-22

Lugares, «Dejé la bici aquí», Notas de voz, pila del reloj, lugares/bici al teléfono y mapa.

Revisión de usabilidad y lógica de las nuevas funciones de **JJAS Tools** (sin modificar archivos ni ejecutar comandos), ordenada de mayor a menor severidad.

---

## Hallazgos — Severidad ALTA

### 1. [ALTA] «Repetir última» reproduce la nota por el altavoz si no hay audífonos (y `onVoiceNote` no revalida tras esperar el archivo)
- **Archivo:** [VoiceNotes.kt:98-105](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L98-L105), [VoiceNotes.kt:114-120](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L114-L120), [VoiceNotes.kt:130-152](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L130-L152) y [voice.js:51-52](../../zepp/jjas-tools/page/voice.js#L51-L52)
- **Qué vive el usuario:** Aunque la app promete *"Sin audífonos no suenan"*, si toca **▶ Repetir última** en el reloj (incluso por accidente) o en el teléfono sin audífonos conectados, el teléfono anuncia *"Nota de …"* y reproduce el audio de WhatsApp por el altavoz. También ocurre si los audífonos se desconectan durante los hasta 9 s en que `onVoiceNote` espera a que WhatsApp termine de bajar el `.opus`.
- **Por qué pasa:** `replay()` llama directo a `play()` sin comprobar `headphones(ctx)`, y `play()` tampoco lo verifica:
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
  Y en `onVoiceNote()` (`VoiceNotes.kt:98`), `headphones(ctx)` solo se valida al inicio, no dentro de `attempt()` antes de llamar `play()`. Además, `voice.js:51-52` muestra **▶ Repetir última** como botón principal (`C.primary`) aunque `!st.headphones`.
- **Propuesta concreta:** Verificar `headphones(ctx)` dentro de `play()` (y devolver `"sin_audifonos"` en `replay()` si no hay audífonos para avisar con toast tanto en reloj como en teléfono). En `voice.js`, mostrar aviso o atenuar el botón cuando `!st.headphones`.

---

### 2. [ALTA] El aviso nocturno de pila del reloj casi nunca se dispara en un Bip Max y el servicio muere tras reiniciar
- **Archivo:** [app-service/battery.js:12-29](../../zepp/jjas-tools/app-service/battery.js#L12-L29), [utils/charge.js:58-68](../../zepp/jjas-tools/utils/charge.js#L58-L68), [utils/battery.js:12-21](../../zepp/jjas-tools/utils/battery.js#L12-L21) y [app.json:59-63](../../zepp/jjas-tools/app.json#L59-L63)
- **Qué vive el usuario:** Llega a la noche con batería baja y el aviso *"Carga el reloj"* nunca llega. Además, si el reloj se reinicia (o se descarga por completo), el servicio de fondo no vuelve a arrancar hasta que el usuario abre manualmente JJAS Tools, perdiendo ciclos de carga y avisos.
- **Por qué pasa:**
  ```js
  // app-service/battery.js:27
  this.b.onChange(this.f)
  ```
  ```js
  // utils/charge.js:61
  if (h < 21 || h >= 23 || (st && st.charging)) return null
  ```
  `this.f` solo corre cuando la pila cambia 1 %. En un Bip Max (que gasta ~0.3–0.6 %/h, y menos aún en reposo de noche), es muy común que pase toda la ventana de 2 horas (21:00–23:00) sin bajar ni 1 %, así que `nightWarn` nunca se evalúa. Además, `ensureService()` solo se llama desde `page/index.js:15`; un `app-service` de Zepp OS no se relanza solo tras reiniciar el reloj.
- **Propuesta concreta:** Programar una alarma diaria (p. ej. 21:30) con `@zos/alarm` (el permiso `device:os.alarm` ya está en [app.json:18](../../zepp/jjas-tools/app.json#L18)) que despierte el servicio para evaluar `nightWarn` aunque no haya habido cambio de 1 % y reanude el monitoreo tras reinicios.

---

### 3. [ALTA] «Dejé la bici aquí» en `Bici` se cancela en silencio al apagarse la pantalla y no permite cancelar manualmente
- **Archivo:** [page/bike.js:36](../../zepp/jjas-tools/page/bike.js#L36), [page/bike.js:39-59](../../zepp/jjas-tools/page/bike.js#L39-L59), [page/bike.js:124](../../zepp/jjas-tools/page/bike.js#L124) y [utils/ui.js:58](../../zepp/jjas-tools/utils/ui.js#L58)
- **Qué vive el usuario:** Estaciona la bici, toca «Dejé la bici aquí», la pantalla salta hasta arriba ocultando el indicador de búsqueda y a los 5–15 s la pantalla se apaga por tiempo de espera (antes de que un GPS en frío consiga señal en 20–45 s). Al volver a prender el reloj, el botón reaparece sin guardar nada y sin ningún aviso. Por otro lado, si lo tocó por error bajo techo, no puede cancelar los 90 s de búsqueda.
- **Por qué pasa:** A diferencia de [place.js:20](../../zepp/jjas-tools/page/place.js#L20) (`setPageBrightTime({ brightTime: 120000 })`), `bike.js` no extiende el brillo de pantalla; al apagarse, entra `onPause()`:
  ```js
  // page/bike.js:36, 43-44, 124
  onPause() { this.stopPark() },
  ...
  this.draw() // llama s.clear() -> scrollTo({ y: 0 })
  this.parkTimer = setTimeout(..., 90000)
  ...
  if (this.parking) s.card('Buscando GPS…', 'Guardando dónde la dejaste', { bg: C.variant, onClick: () => {} })
  ```
- **Propuesta concreta:** Llamar `setPageBrightTime({ brightTime: 95000 })` al entrar en `park()` y `resetPageBrightTime()` en `stopPark()`. Hacer que tocar la tarjeta `'Buscando GPS…'` cancele (`'Toca para cancelar'`) y mostrar el estado de guardado en la parte superior mientras `this.parking` está activo.

---

### 4. [ALTA] Carrera en `/nota/repetir` y `/nota/detener`: el reloj recibe el estado `playing` viejo y no muestra `■ Detener`
- **Archivo:** [BalanceServer.kt:75-84](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L75-L84), [VoiceNotes.kt:114-128](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L114-L128) y [voice.js:50-52](../../zepp/jjas-tools/page/voice.js#L50-L52)
- **Qué vive el usuario:** Toca **▶ Repetir última** en el reloj; la nota empieza a sonar, pero la pantalla del reloj sigue mostrando **▶ Repetir última** en vez de **■ Detener** (tiene que tocar *Actualizar* para poder pararla). Al tocar **■ Detener**, el audio se detiene pero el botón en el reloj se queda en **■ Detener**.
- **Por qué pasa:** `replay()` y `stop()` encolan el cambio de `_ui.value.playing` con `main.post { ... }` y regresan antes de que el hilo principal lo ejecute; inmediatamente después `BalanceServer` serializa el estado anterior:
  ```kotlin
  // BalanceServer.kt:79-83
  path.startsWith("/nota/repetir") -> if (!v.replay()) return """{"ok":false,"error":"sin_nota"}"""
  path.startsWith("/nota/detener") -> v.stop()
  ...
  return v.json()
  ```
- **Propuesta concreta:** Actualizar `_ui.value` (al menos `playing`) de forma síncrona antes de retornar de `replay()`/`stop()` —o sincronizar brevemente con el hilo principal— para que `v.json()` siempre devuelva el estado resultante.

---

### 5. [ALTA] `stop()` no cancela una reproducción durante el TTS, y dos notas seguidas se empalman y fugan `AudioFocus`
- **Archivo:** [VoiceNotes.kt:122-176](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L122-L176)
- **Qué vive el usuario:** Si pulsa **Detener** (o apaga el interruptor) mientras el TTS se inicializa o mientras dice *"Nota de …"*, el audio de WhatsApp arranca de todos modos un momento después (y la UI cree que ya no está sonando). Si llegan dos notas casi seguidas o toca Repetir dos veces rápido, pueden reproducirse encimadas y dejar Spotify pausado al terminar.
- **Por qué pasa:** No existe un token/generación de reproducción que invalide callbacks viejos:
  ```kotlin
  // VoiceNotes.kt:158-169
  override fun onDone(id: String?) { then() }
  @Deprecated("old API") override fun onError(id: String?) { then() }
  ...
  tts = TextToSpeech(ctx.applicationContext) { st ->
      ttsReady = st == TextToSpeech.SUCCESS
      if (ttsReady) { tts?.language = Locale("es", "MX"); speak(ctx, text, then) } else then()
  }
  ```
  Si `stop()` corre mientras `TextToSpeech` inicializa (o si `tts.stop()` dispara `onError`), `then()` (`startAudio`) arranca `MediaPlayer` después del `stop()`. Además, `play()` (`VoiceNotes.kt:135`) pide un nuevo `focus` sin llamar `release()` antes (fugando el `AudioFocusRequest` previo), y `startAudio` (`140`) sobrescribe `player` sin liberar el anterior.
- **Propuesta concreta:** Llevar un contador `playSeq` incrementado en `play()` y `stop()`; comprobar `if (seq != playSeq) return` dentro del callback de `TextToSpeech`, `UtteranceProgressListener` y `startAudio`. Llamar `release()` y limpiar `player` antes de iniciar uno nuevo.

---

### 6. [ALTA] Timers huérfanos en `ui.js` (`card` y `stepper`) al redibujar o salir: disparan `onLong` o dejan `stepper` repitiendo en bucle
- **Archivo:** [utils/ui.js:55-59](../../zepp/jjas-tools/utils/ui.js#L55-L59), [utils/ui.js:105-120](../../zepp/jjas-tools/utils/ui.js#L105-L120), [utils/ui.js:192-217](../../zepp/jjas-tools/utils/ui.js#L192-L217) (impacta [places.js:28](../../zepp/jjas-tools/page/places.js#L28) y [bike.js:81,138](../../zepp/jjas-tools/page/bike.js#L81))
- **Qué vive el usuario:**
  - Si mantiene presionado `+` o `−` en la autonomía de `Bici` y a los 1.2 s dispara `rangeTimer` (`bike.js:138` → `this.draw()`), los widgets se destruyen pero el `setInterval(..., 180)` sigue corriendo para siempre: el reloj vibra y sube/baja la autonomía cada 180 ms hasta llegar a 5 o 200 km incluso después de salir de la pantalla.
  - Si mantiene presionada una tarjeta en `Lugares` o `Bici` justo cuando un evento asíncrono (GPS o `/rodadas`) redibuja la pantalla, el `setTimeout` de 600 ms sigue vivo, llama `rect.setProperty(...)` sobre un widget ya borrado y ejecuta `onLong()`.
- **Por qué pasa:** `makeScreen().clear()` borra widgets pero no cancela timers activos creados en `card()` (`timer`) ni en `stepper()` (`wait`, `rep`):
  ```js
  // utils/ui.js:55-59 y 208
  clear() {
    widgets.splice(0).forEach((w) => ui.deleteWidget(w))
    y = 0
    scrollTo({ y: 0 })
  }
  ...
  wait = setTimeout(() => { wait = null; repeated = true; step(); rep = setInterval(step, 180) }, 400)
  ```
  Además, `card()` (`ui.js:116`) asigna `timer = setTimeout(...)` sin limpiar un `timer` previo si llegaran dos `CLICK_DOWN`.
- **Propuesta concreta:** Mantener una lista `cleanups` en `makeScreen()` que `clear()` ejecute (y llamarla también en `onDestroy` de las páginas) para cancelar `timer`, `wait` y `rep`. En `card.press()`, limpiar cualquier `timer` previo antes de crear uno nuevo.

---

### 7. [ALTA] Tras reiniciar el teléfono o cerrarse `MainActivity`, el reloj dice «Sin teléfono» aunque `VoiceNoteListener` sí esté corriendo
- **Archivo:** [VoiceNotes.kt:195-206](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L195-L206), [BalanceServer.kt:39-56](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L39-L56) y [AndroidManifest.xml:27-85](../../phone/app/src/main/AndroidManifest.xml#L27-L85)
- **Qué vive el usuario:** Después de reiniciar el Galaxy S23 o cuando Android mata la app en segundo plano, las notas de voz siguen sonando en los audífonos (Android mantiene enlazado `VoiceNoteListener`), pero el reloj no puede controlarlas ni enviar `Lugares`/`Bici` y muestra **"Sin teléfono — Abre JJAS Tools en el teléfono"** hasta abrir manualmente la app (o hasta que corra `RideWorker` una hora después, solo si no hay batería baja).
- **Por qué pasa:** `AndroidManifest.xml` no declara una subclase de `Application`, y `VoiceNoteListener` (`VoiceNotes.kt:195-206`) nunca invoca `BalanceServer.start(this)`:
  ```kotlin
  // VoiceNotes.kt:204-205
  VoiceNotes.load(this)
  VoiceNotes.onVoiceNote(this, from, sbn.postTime)
  ```
- **Propuesta concreta:** Crear una clase `Application` (registrada en `AndroidManifest.xml`) cuyo `onCreate()` inicie `BalanceServer.start(this)` y cargue `WatchState` y `VoiceNotes`; además, llamar `BalanceServer.start(this)` en `VoiceNoteListener.onListenerConnected()`.

---

## Hallazgos — Severidad MEDIA

### 8. [MEDIA] «Carga la bici» en el teléfono ignora rodadas reales si abriste `Bici` antes de que Zepp subiera la rodada a Health Connect
- **Archivo:** [WatchState.kt:60-74](../../phone/app/src/main/java/com/jjas/tools/phone/watch/WatchState.kt#L60-L74) y [page/bike.js:72](../../zepp/jjas-tools/page/bike.js#L72)
- **Qué vive el usuario:** Termina una rodada a las 08:00 y a las 08:02 abre `Bici` en el reloj (Zepp aún no sincronizó la rodada a Health Connect). A las 08:15 Zepp sube la rodada y el teléfono la lee, pero nunca envía la notificación **"Carga la bici"** aunque la pila ya bajó del 25 %. También, si `POST_NOTIFICATIONS` estaba denegado, `warnedFor` se marca igual y no avisará aunque luego conceda el permiso.
- **Por qué pasa:** `fetchRides()` llama `sendBike(this)` (`bike.js:72`) guardando `ts = 08:02` sin esa rodada en `seen`. Cuando el teléfono la recibe después:
  ```kotlin
  // WatchState.kt:66
  val extra = rides.filter { it.id !in seen && it.end > b.optLong("ts") && it.end > chargeTs && it.km >= 0.2 }.sumOf { it.km }
  ```
  `it.end > b.optLong("ts")` (`08:00 > 08:02`) es falso y la descarta.
- **Propuesta concreta:** Filtrar por `it.id !in seen && it.end > chargeTs && it.end >= importFrom` (enviando `importFrom` en `sendBike`, en lugar de cortar por `ts`). Marcar `warnedFor` únicamente si la notificación tiene permiso y se envió sin error.

---

### 9. [MEDIA] `POST /lugares` y `POST /bici` fallan en silencio sin reintento, y «Olvidar» destruye la página antes de terminar el envío
- **Archivo:** [utils/phone.js:12-24](../../zepp/jjas-tools/utils/phone.js#L12-L24), [page/place.js:56](../../zepp/jjas-tools/page/place.js#L56) y [page/places.js:19,38](../../zepp/jjas-tools/page/places.js#L19)
- **Qué vive el usuario:**
  - Al tocar **Olvidar** en un lugar, desaparece del reloj pero puede quedarse indefinidamente en el mapa del teléfono.
  - Si guarda dónde dejó la bici sin conexión con el teléfono (o con `BalanceServer` caído), al abrir el mapa más tarde en el teléfono sigue viendo el lugar viejo o *"Aún nada"*, porque el reloj nunca reintenta enviarlo hasta que vuelva a guardar otro lugar.
- **Por qué pasa:**
  ```js
  // page/place.js:56
  store.setPlaces(clearPlace(placesList(store.places()), p.id)); sendPlaces(this); toast(`${p.name}: olvidado`); back()
  ```
  `sendPlaces(this)` es asíncrono y `back()` destruye de inmediato la página `BasePage`. Además, `utils/phone.js:15` hace `.catch(() => {})` sin marcar un envío pendiente y `places.js` nunca sincroniza al abrir.
- **Propuesta concreta:** Guardar una bandera `placesDirty` en `store` al guardar/olvidar (y limpiarla solo cuando `POST /lugares` responda `ok: true`), reintentándola al abrir `places.js`/`bike.js`; en `place.js:56`, esperar brevemente la promesa (o depender del `placesDirty` al regresar a `places.js` en `onResume()`).

---

### 10. [MEDIA] Toque largo de 0.6 s en la lista de `Lugares` sobrescribe dónde dejaste la bici sin deshacer ni aviso en la tarjeta
- **Archivo:** [page/places.js:56-62](../../zepp/jjas-tools/page/places.js#L56-L62) y [utils/ui.js:116](../../zepp/jjas-tools/utils/ui.js#L116)
- **Qué vive el usuario:** En un reloj solo táctil, apoyar el dedo 0.6 s en la tarjeta **Bici** al leer o empezar un scroll lento (<16 px) borra de golpe la ubicación real de la bici y la reemplaza por la actual (también en el teléfono), sin forma de recuperarla. La nota que advierte esto está hasta abajo de la lista (línea 62).
- **Por qué pasa:** `places.js:59` enlaza `onLong: () => this.saveHere(p)` directamente en las tarjetas de navegación con umbral corto de 600 ms (`ui.js:116`), duplicando el botón dedicado *«Actualizar aquí»* que ya existe dentro de [place.js:50](../../zepp/jjas-tools/page/place.js#L50).
- **Propuesta concreta:** Eliminar `onLong` destructivo de la lista principal `places.js` y dejar la actualización solo dentro de `place.js` (o subir el umbral de acciones destructivas a ≥1.2 s y ofrecer un botón temporal *«Deshacer»*).

---

### 11. [MEDIA] Detección de carga del reloj vulnerable a rebotes de +1 %, noches enchufado y falsas alarmas al 30 %
- **Archivo:** [utils/charge.js:13-25,34-37,58-68](../../zepp/jjas-tools/utils/charge.js#L13-L25), [utils/battery.js:31](../../zepp/jjas-tools/utils/battery.js#L31) y [app-service/battery.js:23](../../zepp/jjas-tools/app-service/battery.js#L23)
- **Qué vive el usuario:**
  - Si deja el reloj cargando toda la noche (toca 100 % a las 23:30 y lo desconecta a las 07:00), durante las primeras 2–4 horas puesto el menú dice **`Reloj 100 % · cargando`**, y luego cuenta la descarga desde las 23:30 (distorsionando el ritmo estimado todo el primer día).
  - Si tras días de uso el sensor rebota +1 % (común al terminar GPS o cambiar de temperatura), cierra falsamente el ciclo anterior y reinicia a *"cargado hace 1 min"*.
  - Al llegar a 30 %, el aviso nocturno dice **`"Va en 30 %: no llega a mañana en la noche"`** aunque en un Bip Max 30 % alcance para 2–3 días (contradiciendo lo que dice el menú).
- **Por qué pasa:**
  ```js
  // utils/charge.js:13-25 y 67
  if (lv > last.lv) { if (!st.charging) { st.charging = true; ... } st.top = { lv, ts: now } }
  else if (lv < last.lv && st.charging) { st.charging = false; st.unplug = st.top || ... }
  ...
  return lv <= 30 || short ? day : null
  ```
- **Propuesta concreta:** Exigir un aumento acumulado de ≥2–3 % para considerar que está cargando (filtrando rebotes de 1 %). Cuando haya `info.leftMs` en `nightWarn()`, avisar por `short || lv <= 15` (dejando `lv <= 30` solo como respaldo si aún no hay estimado) y ajustar el mensaje cuando se dispara por porcentaje bajo vs estimado.

---

### 12. [MEDIA] `MapActivity`: pantalla en blanco sin internet, posible bloqueo de tiles OSM y controles tapados en Android 17
- **Archivo:** [MapActivity.kt:16-52](../../phone/app/src/main/java/com/jjas/tools/phone/watch/MapActivity.kt#L16-L52)
- **Qué vive el usuario:**
  - Sin señal (p. ej. estacionamiento subterráneo) o si falla `unpkg.com`, el mapa abre en **blanco total**, sin mostrar siquiera las coordenadas ni el enlace *"Cómo llegar"*.
  - OpenStreetMap suele devolver 403 (*Access blocked*) a `WebView` con User-Agent genérico y `Referer: https://jjas.local/`.
  - En Android 17 (edge-to-edge obligatorio), los botones `+`/`−` quedan debajo de la barra de estado y el crédito inferior debajo de la barra de navegación `(sin verificar en pantalla)`.
- **Por qué pasa:** `MapActivity.kt:37-38` depende de CDN externo sin fallback cuando `typeof L === 'undefined'`; no fija `web.settings.userAgentString`; y `setContentView(web)` (`MapActivity.kt:32`) no aplica `WindowInsets`.
- **Propuesta concreta:** Añadir en el HTML un respaldo si `typeof L === 'undefined'` (lista de lugares con coordenadas y botón directo a Google Maps *"Cómo llegar"*), configurar un `userAgentString` identificable (o empaquetar Leaflet en `assets/`) y aplicar padding por `WindowInsets` (`statusBars` + `navigationBars`) al contenedor del `WebView`.

---

### 13. [MEDIA] En `place.js` (brújula): `here.png` sale rotado, flecha congelada sin GPS, ángulos negativos/cruce de ±180° y texto recortado
- **Archivo:** [page/place.js:45-47,64-84](../../zepp/jjas-tools/page/place.js#L45-L47), [utils/ui.js:139-167](../../zepp/jjas-tools/utils/ui.js#L139-L167) y [utils/places.js:61-66](../../zepp/jjas-tools/utils/places.js#L61-L66)
- **Qué vive el usuario:**
  - Al llegar (`≤40 m`), el ícono `here.png` aparece girado con el último ángulo que tenía la flecha `(sin verificar en pantalla)`.
  - Si pierde señal GPS tras haber tenido señal (o tras llegar), el texto dice *"Buscando GPS…"* pero la flecha se queda congelada apuntando a una dirección vieja (o mostrando `here.png`), pudiendo desorientar al usuario.
  - Cuando el destino está justo detrás (±180°), pequeñas vibraciones de 1° saltan entre `-179°` y `+179°` y redibujan en cada lectura; además `turn()` pasa ángulos negativos (`-180..180`) a `widget.IMG.angle` (documentado como `0..360`) `(sin verificar en pantalla)`.
  - El texto `'Sal a cielo abierto un momento'` (`place.js:64`) en `s.live('', 26, C.dim)` supera el ancho de una sola línea sin `WRAP` y puede recortarse `(sin verificar en pantalla)`.
- **Por qué pasa:**
  ```js
  // utils/ui.js:150, 157, 163-167
  if (Math.abs(a - last) < 4) return
  ...
  img.setProperty(ui.prop.MORE, { ..., src: cur, ..., angle: last })
  ...
  const h = Math.ceil(size * 1.4) // live(): 1 línea, sin text_style.WRAP
  ```
  Y `place.js:64` hace `return` sin actualizar `this.arrow`.
- **Propuesta concreta:** En `dial()`, normalizar `angle` a `[0, 360)` con distancia circular `Math.abs(((a - last + 540) % 360) - 180) < 4`, y resetear `angle: 0` al cambiar a `here.png`. En `place.js:64`, restaurar `arrow.png` en `0°` (o un estado visual neutro) cuando `!this.fix`, y acortar el texto a `'Sal a cielo abierto'` o habilitar `WRAP` (2 líneas) en `live()`.

---

### 14. [MEDIA] En `Bici`, el reloj dice «Rodadas al día» aunque falle Health Connect en segundo plano, «Buscar rodadas» devuelve caché 45 s y el lock bloquea `MainActivity`
- **Archivo:** [BalanceServer.kt:41,61-72](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L61-L72), [RideSync.kt:74-96](../../phone/app/src/main/java/com/jjas/tools/phone/rides/RideSync.kt#L74-L96), [page/bike.js:62-82,144](../../zepp/jjas-tools/page/bike.js#L62-L82) y [HomeScreen.kt:117-121](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L117-L121)
- **Qué vive el usuario:**
  - Si falta el permiso `READ_HEALTH_DATA_IN_BACKGROUND` (o Health Connect tarda >8 s), el reloj dice **"Rodadas del reloj al día (se suman solas)"** aunque no leyó nada nuevo, y en `HomeScreen` no aparece botón para dar ese permiso.
  - Si el usuario toca **Buscar rodadas** en los 45 s posteriores a abrir `Bici`, no consulta Health Connect de nuevo y devuelve la caché.
  - Si el reloj consulta `/rodadas` justo al abrir `MainActivity`, la pantalla del teléfono puede trabarse hasta 8 s.
- **Por qué pasa:** `RideSync.kt:75,90` solo verifica `permissions` (sin `BACKGROUND`); al fallar en segundo plano con `SecurityException`, `BalanceServer.kt:66` traga la excepción (`fresh = false`) pero responde `access = true`, y `bike.js:68-73` ignora `body.fresh`. Además, `BalanceServer.kt:64` usa `synchronized(this)`, el mismo monitor que `BalanceServer.start()` llamado en el hilo UI de `MainActivity.onCreate()`.
- **Propuesta concreta:** Usar un `syncLock = Any()` dedicado en `rides()`, soportar `?forzar=1` desde el botón *Buscar rodadas*, mostrar un aviso en `bike.js` cuando `body.fresh === false`, y revisar `BACKGROUND` en `RideSync`/`HomeScreen` cuando `backgroundSupported(ctx)` es verdadero.

---

### 15. [MEDIA] En `Notas de voz` del reloj, los toques durante una petición vibran y se descartan en silencio (y callbacks corren tras cerrar la página)
- **Archivo:** [page/voice.js:17-31,50-55](../../zepp/jjas-tools/page/voice.js#L17-L31) y [page/bike.js:35,81,135-138](../../zepp/jjas-tools/page/bike.js#L35)
- **Qué vive el usuario:** Al abrir `Notas de voz` y tocar rápido **■ Detener**, **▶ Repetir última** o **Apagar**, el reloj vibra como si hubiera aceptado el toque, pero no hace absolutamente nada porque la petición inicial `ask('')` sigue en curso (hasta 8 s si el teléfono tarda). Si además sale de `voice.js` o `bike.js` antes de que termine el HTTP o `sendTimer` (2 s), el callback intenta redibujar o enviar desde una página ya destruida.
- **Por qué pasa:**
  ```js
  // page/voice.js:20 y 50
  if (this.busy) return
  ...
  onClick: () => { buzz(); this.ask('/detener') }
  ```
  Y en `bike.js:35`, `onDestroy()` limpia `this.rangeTimer` pero olvida `this.sendTimer`; ni `voice.js` ni `bike.js` guardan una bandera `this.dead` para omitir `this.draw()` tras `onDestroy()`.
- **Propuesta concreta:** Mover `buzz()` dentro de `ask()` solo cuando la acción sí se despacha (o permitir que acciones explícitas como `/detener` se encolen tras la consulta inicial), y añadir `this.dead = true` + limpieza de `this.sendTimer` en `onDestroy()`.

---

## Hallazgos — Severidad BAJA

### 16. [BAJA] Bocinas Bluetooth y estéreo del carro cuentan como «audífonos» y notas largas con pantalla bloqueada pueden cortarse
- **Archivo:** [VoiceNotes.kt:66-74,140-146](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L66-L74) y [AndroidManifest.xml](../../phone/app/src/main/AndroidManifest.xml)
- **Qué vive el usuario:** Con el teléfono conectado a una bocina Bluetooth o al carro, las notas de voz suenan en altavoz pese a que la intención declarada es que no cuenten. Además, con el teléfono bloqueado en el bolsillo, una nota larga (>30 s) puede entrecortarse si el CPU entra en suspensión.
- **Por qué pasa:** `AudioDeviceInfo.TYPE_BLUETOOTH_A2DP` (`VoiceNotes.kt:70`) incluye audífonos, bocinas y autos por igual. Y `MediaPlayer` no llama `setWakeMode(ctx, PowerManager.PARTIAL_WAKE_LOCK)`.
- **Propuesta concreta:** Añadir `WAKE_LOCK` y `setWakeMode` en `MediaPlayer`; si quieres excluir carro/bocina de verdad, permitir elegir/filtrar por nombre de dispositivo Bluetooth o `BluetoothClass` (o aclarar en la UI que aplica a cualquier audio Bluetooth).

---

### 17. [BAJA] `VoiceNotes` escanea archivos en el hilo principal, no cubre la ruta de WhatsApp Business y puede leer una nota que tú mismo enviaste
- **Archivo:** [VoiceNotes.kt:83-105,197](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L83-L105)
- **Qué vive el usuario:** En WhatsApp Business (`com.whatsapp.w4b`) nunca encuentra el audio. Si acabas de enviar una nota y segundos después llega otra que tarda en bajar, puede reproducirte tu propia nota recién enviada. Y los hasta 7 reintentos de lectura de disco ocurren en el hilo principal (pudiendo provocar tirones si la app está abierta).
- **Por qué pasa:** `VoiceNoteListener` acepta `com.whatsapp.w4b` (`197`) pero `dir()` (`83-84`) solo apunta a `com.whatsapp`; en `WhatsApp Voice Notes`, las notas enviadas también se guardan en la carpeta semanal `YYYYWW` (no en `Sent`), así que `newest(postedAt - 90_000)` puede elegirlas; y `attempt()` corre vía `main.post`.
- **Propuesta concreta:** Ejecutar `newest()` en un hilo de I/O, resolver la carpeta según `sbn.packageName`, y cancelar reintentos previos cuando llegue una actualización de notificación del mismo chat.

---

### 18. [BAJA] Al ajustar autonomía en `Bici`, el redibujo regresa el scroll al inicio y «Deshacer último viaje» usa un estado capturado viejo
- **Archivo:** [page/bike.js:120,133-140](../../zepp/jjas-tools/page/bike.js#L120) y [utils/ui.js:58](../../zepp/jjas-tools/utils/ui.js#L58)
- **Qué vive el usuario:** Mientras ajusta la autonomía al fondo de `Bici`, si pausa 1.2 s, la pantalla brinca hasta arriba `(sin verificar en pantalla)`. Si toca **Deshacer último viaje** dentro de esos 1.2 s tras mover la autonomía, el ajuste de autonomía se revierte.
- **Por qué pasa:** `rangeTimer` (`bike.js:138`) llama `this.draw()` → `scrollTo({ y: 0 })`, y `bike.js:120` usa `bikeUndo(b)` con el `b` capturado al dibujar en vez de `store.bike()`.
- **Propuesta concreta:** Usar `bikeUndo(store.bike())` en `bike.js:120` y evitar el `scrollTo({ y: 0 })` en redibujos in-place (o actualizar la parte superior solo cuando el usuario vuelva a subir).

---

### 19. [BAJA] Textos desactualizados/inconsistentes, falta de contexto en `VoiceCard` y `ServerSocket` sin `reuseAddress`
- **Archivo:** [HomeScreen.kt:111,172-213,229](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L111), [MapActivity.kt:44](../../phone/app/src/main/java/com/jjas/tools/phone/watch/MapActivity.kt#L44) y [BalanceServer.kt:47](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L47)
- **Qué vive el usuario:**
  - `HomeScreen.kt:111` menciona *"Samsung Health"* (aunque ahora el Bip Max usa Zepp → Health Connect) y `HomeScreen.kt:229` menciona *"las llaves"* (que no existe en `DEFAULT_PLACES` de [utils/places.js:11-17](../../zepp/jjas-tools/utils/places.js#L11-L17)).
  - `VoiceCard` no muestra si hay audífonos conectados ni cuál es la última nota guardada (quién y hace cuánto), y `HomeScreen` tampoco indica si falta el permiso `POST_NOTIFICATIONS` para *"Carga la bici"*.
  - En `MapActivity.kt:44`, `ago(ts)` dice *"hace un momento"* durante los primeros 59 minutos (a diferencia del reloj y de `HomeScreen`).
  - En `BalanceServer.kt:47`, `ServerSocket(PORT, ...)` hace `bind` sin `reuseAddress = true`, pudiendo fallar temporalmente tras un reinicio rápido del proceso.
- **Propuesta concreta:** Actualizar textos a Zepp/Bip Max y lugares reales, mostrar última nota/audífonos/permiso de notificaciones en `HomeScreen`, mostrar minutos en `MapActivity.ago()`, y usar `ServerSocket().apply { reuseAddress = true; bind(...) }`.

---

## 5 cosas que están bien hechas

1. **Lógica pura separada de la UI y sensores** ([utils/places.js](../../zepp/jjas-tools/utils/places.js), [utils/charge.js](../../zepp/jjas-tools/utils/charge.js), [utils/bike.js](../../zepp/jjas-tools/utils/bike.js)): Mantener Haversine, rumbo, ciclos de carga y cálculo de autonomía sin dependencias de `@zos/*` hace el código fácil de razonar, probar en Node y depurar.
2. **Codificación JSON solo-ASCII en el envío al teléfono** ([utils/phone.js:10](../../zepp/jjas-tools/utils/phone.js#L10)): Escapar no-ASCII a `\uXXXX` evita descuadres entre bytes de `Content-Length` y caracteres en `BalanceServer.kt:95-99` (por ejemplo con *"Parquímetro"*).
3. **Respaldo «norte arriba» y cuidado del GPS en `Lugares`** ([utils/gps.js](../../zepp/jjas-tools/utils/gps.js), [page/place.js:77-80](../../zepp/jjas-tools/page/place.js#L77-L80)): Encender GPS/brújula solo mientras las pantallas están visibles y degradar con claridad a *"norte arriba"* con instrucción de calibración en 8 cuando la brújula no está lista es una muy buena decisión para un reloj.
4. **Refresco automático en vivo en el teléfono** ([BalanceServer.kt:47](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L47), [WatchState.kt:26-27](../../phone/app/src/main/java/com/jjas/tools/phone/watch/WatchState.kt#L26-L27), [HomeScreen.kt:178-186,221](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L178-L186)): Limitar el servidor estrictamente a `127.0.0.1`, actualizar `PlacesCard` en vivo mediante `StateFlow` y re-evaluar los permisos de `VoiceCard` en `ON_RESUME` al volver de Ajustes da una experiencia fluida y segura.
5. **Deduplicación de notificaciones repetidas en `VoiceNotes` y reutilización del lugar `'bike'`** ([VoiceNotes.kt:102](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L102), [page/bike.js:123-128](../../zepp/jjas-tools/page/bike.js#L123-L128)): Comparar `f.absolutePath != lastFile` evita reproducir dos veces la misma nota cuando WhatsApp actualiza la notificación, y enlazar *«Dejé la bici aquí»* directamente al slot `'bike'` de `Lugares` mantiene una sola fuente de verdad.

Si quieres, el siguiente paso puede ser armar un plan concreto de correcciones priorizado (empezando por los 7 hallazgos de severidad alta) para implementarlos cuando me indiques.
