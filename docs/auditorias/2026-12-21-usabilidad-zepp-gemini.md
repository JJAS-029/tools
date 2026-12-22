# Auditoría de usabilidad (Amazfit Bip Max, Zepp OS)

> **Alcance y adaptación al dispositivo:** Revisión contra [usabilidad-wear.md](../../docs/standards/usabilidad-wear.md) adaptada al **Amazfit Bip Max** (Zepp OS 6, API 4.4, pantalla cuadrada de 432×514 con esquinas redondeadas, solo táctil, sin corona —regla `T4` evaluada como ergonomía táctil/scroll—, botón físico único, gesto atrás desde el borde izquierdo y mitad derecha visible bajo manga larga o chamarra). Las comprobaciones visuales dependientes de tipografía o renderizado real del reloj se marcan como **sin verificar** y se respaldan con la aritmética exacta de [ui.js](../../zepp/jjas-tools/utils/ui.js) y [layout.js](../../zepp/caratula/watchface/layout.js).

---

## Hallazgos

### 1. Mantener presionado puede dispararse al soltar un scroll y no avisa al cumplirse los 600 ms
- **ID:** `E1` (y `T3`)
- **Severidad:** Alta
- **Dónde:** [ui.js](../../zepp/jjas-tools/utils/ui.js#L92-L104) — Todas las tarjetas destructivas (`Terminar sesión`, `Descartar sesión`, `Cargué al 100 %`, `Terminar viaje`, borrar favoritos).
- **Qué vive el usuario:** Al hacer scroll o resbalar el dedo sudoroso sobre una tarjeta destructiva y soltar ahí sin haber iniciado el toque en ella, la acción destructiva se dispara de golpe (borra la sesión de gym, reinicia la batería de la bici o cierra el viaje del Metro). Además, al mantener presionado a propósito, no hay vibración al cumplir los 600 ms (solo al soltar), y en favoritos un toque dudoso >600 ms borra el favorito sin confirmación.
- **Evidencia:**
  ```js
  let down = 0
  const press = () => { down = Date.now(); rect.setProperty(ui.prop.MORE, { color: lighten(bg) }) }
  const release = () => {
    rect.setProperty(ui.prop.MORE, { color: bg })
    const held = Date.now() - down >= 600
    if (onLong && held) { buzz(); onLong() }
    else if (onLong && !onClick) toast('Mantén presionado')
    else if (onClick) onClick()
  }
  ```
  Si `CLICK_UP` llega con `down === 0` (no hubo `CLICK_DOWN` en esa tarjeta), `Date.now() - 0 >= 600` siempre es `true`; tampoco se reinicia `down = 0` ni se cancela al arrastrar el dedo para hacer scroll (`MOVE`).
- **Propuesta:** Ignorar `release` si `!down`, reiniciar `down = 0` al soltar o al salir/arrastrar (`MOVE_OUT` o desplazamiento vertical >16 px), y lanzar un `setTimeout(..., 600)` en `press` que vibre y ejecute `onLong()` al cumplirse los 600 ms (marcando `fired = true` para no disparar `onClick` al soltar).

---

### 2. Rodadas de Health Connect pueden descontar viajes previos a la carga o duplicar viajes manuales
- **ID:** `E4` (y `E2`)
- **Severidad:** Alta
- **Dónde:** [bike.js](../../zepp/jjas-tools/utils/bike.js#L40-L49), [bike.js](../../zepp/jjas-tools/utils/bike.js#L90-L107) y [bike.js (pantalla)](../../zepp/jjas-tools/page/bike.js#L26-L44) — Bici · Carga al 100 % y sincronización automática.
- **Qué vive el usuario:** El usuario rueda a casa, pone a cargar la bici y marca «Cargué al 100 %» mientras la app del teléfono estaba cerrada; al día siguiente, al abrir Bici con el teléfono activo, se importa la rodada de ayer y se descuenta de la pila recién cargada. Igualmente, si registra «Ida al trabajo» a mano porque aún no llegaba de Health Connect, cuando Zepp la sincroniza después se descuenta por segunda vez.
- **Evidencia:**
  ```js
  export function bikeCharge(b, now) {
    ...
    return Object.assign({}, b, { chargeTs: now, trips: [], avgDaily: avg })
  }
  ```
  ```js
  if (r.end < bike.importFrom || !(r.km >= MIN_RIDE_KM)) return
  const before = bike
  bike = bikeAddKm(bike, r.km, r.end)
  ```
  `bikeCharge` no avanza `importFrom`, e `importRides` no verifica `r.end < bike.chargeTs` ni contrasta contra viajes manuales recientes en `b.trips`.
- **Propuesta:** En `importRides()`, ignorar rodadas con `r.end < (bike.chargeTs || 0)` y actualizar `importFrom = Math.max(b.importFrom || 0, now)` dentro de `bikeCharge()`. Para evitar duplicados con toques manuales, si existe un viaje en `b.trips` dentro de ±30 min de `r.end` con distancia cercana, reemplazarlo por los km reales del GPS en lugar de sumar ambos.

---

### 3. «Copiado ✓» borra el resumen de gym con un solo toque y sin deshacer
- **ID:** `E1`
- **Severidad:** Alta
- **Dónde:** [gymsum.js](../../zepp/jjas-tools/page/gymsum.js#L22-L23) y [gymwatch.js](../../zepp/jjas-tools/utils/gymwatch.js#L63-L70) — Gym · Resumen «Por copiar a KeepStrong».
- **Qué vive el usuario:** Mientras hace scroll en el resumen para pasar sus series a mano a KeepStrong, un toque accidental en el botón azul «Copiado ✓» quita la sesión de «Por copiar» al instante; si ya se había enviado a la PC (`x.sent === true`), `tidy()` la borra definitivamente de `LocalStorage` y el usuario pierde los datos antes de copiarlos.
- **Evidencia:**
  ```js
  s.card('Copiado ✓', 'Ya lo pasé a KeepStrong', { bg: C.primary, fg: C.onPrimary, subFg: C.onPrimary,
    onClick: () => { buzz(); markCopied(x.id); back() } })
  ```
  ```js
  const tidy = (list) => list.filter((y) => !(y.copied && y.sent))
  ```
- **Propuesta:** Cambiar «Copiado ✓» a `onLong` («Mantén presionado · ya lo pasé a KeepStrong») para igualarlo al patrón del resto de acciones irreversibles, o conservar al menos la última sesión copiada accesible hasta la siguiente sesión.

---

### 4. Al volver a la serie de gym tras apagarse la pantalla o sonar la alarma se pierde el ajuste y puede quedar desfasada
- **ID:** `E2` (y `E4`)
- **Severidad:** Alta
- **Dónde:** [gymset.js](../../zepp/jjas-tools/page/gymset.js#L17-L27) y [gymset.js](../../zepp/jjas-tools/page/gymset.js#L102-L108) — Gym · Pantalla de serie en curso.
- **Qué vive el usuario:** Si ajusta el peso o las reps durante el descanso y salta la alarma de fin de descanso (`page/gymset` con `param: 'descanso'`), se abre una instancia nueva y pierde su ajuste porque `this.draft` solo vive en memoria. Además, si vuelve por `onResume()` a una instancia anterior de `gymset`, no redibuja la pantalla (mostrando una serie vieja y registrando el borrador viejo al tocar «Hecha»), y si la sesión ya se terminó/descartó tampoco cierra la pantalla y deja botones rotos.
- **Evidencia:**
  ```js
  build() {
    ...
    this.ses = store.gymSes()
    if (!this.ses) { back(); return }
    this.draft = nextSet(this.ses)
    ...
  },
  onResume() { this.ses = store.gymSes(); if (this.ses) this.tick() },
  ```
- **Propuesta:** Persistir el borrador actual (`draft`) dentro de `gymSes` cada vez que cambian peso o reps. En `onResume()`, si `!this.ses` ejecutar `back()`; si `this.ses` existe, refrescar `this.draft` y llamar `this.draw()` cuando el estado guardado haya cambiado.

---

### 5. Sesiones de gym pendientes de subir a la PC se borran en silencio al pasar de 5
- **ID:** `E2` (y `U4`)
- **Severidad:** Alta
- **Dónde:** [store.js](../../zepp/jjas-tools/utils/store.js#L41), [gymwatch.js](../../zepp/jjas-tools/utils/gymwatch.js#L35-L46) y [gym.js](../../zepp/jjas-tools/page/gym.js#L53-L82) — Gym · Sincronización diferida con la PC.
- **Qué vive el usuario:** Si entrena más de 5 veces sin conectarse a la PC (aunque ya haya marcado cada entrenamiento como «Copiado ✓» en KeepStrong), `gymCopy` conserva las sesiones no enviadas en la misma lista de máximo 5 elementos. Al terminar la 6.ª sesión, `l.slice(-5)` elimina silenciosamente la más vieja antes de llegar a la PC, y `page/gym.js` nunca indica que haya sesiones sin subir.
- **Evidencia:**
  ```js
  setGymCopy: (l) => put('gymCopy', l.slice(-5)),
  ```
  ```js
  const tidy = (list) => list.filter((y) => !(y.copied && y.sent))
  ```
- **Propuesta:** No recortar entradas con `!sent` ni `!copied` (o separar la cola pendiente de envío con mayor capacidad) y mostrar en [gym.js](../../zepp/jjas-tools/page/gym.js#L63-L66) una nota breve cuando existan sesiones esperando conexión con la PC (`«X sesiones pendientes de subir a la PC»`).

---

### 6. Aprobar permisos de Claude: el refresco cada 15 s salta el scroll al botón «Permitir», sin estado de envío y con resumen truncado sin aviso
- **ID:** `E1` (y `T3`, `U2`)
- **Severidad:** Alta
- **Dónde:** [koala.js](../../zepp/jjas-tools/page/koala.js#L36-L59), [koala.js](../../zepp/jjas-tools/page/koala.js#L81-L87) y [ui.js](../../zepp/jjas-tools/utils/ui.js#L46-L50) — Koala y agentes · Permisos de Claude.
- **Qué vive el usuario:** Mientras baja la pantalla para consultar cuotas de Claude/Gemini, el refresco de cada 15 s llama `s.clear()` → `scrollTo({ y: 0 })`; si justo entra un permiso nuevo, el botón azul «Permitir» aparece de golpe bajo su dedo y un solo toque puede aprobar un comando sin haberlo leído. Además, el resumen se corta a 140 caracteres sin «…», los botones siguen activos sin «Enviando…» (permitiendo dobles envíos durante hasta 12 s) y permanecen pulsables incluso cuando falta el token.
- **Evidencia:**
  ```js
  start() { this.stop(); this.timer = setInterval(() => this.load(), EVERY_MS) },
  ...
  if (p && p.id) {
    s.stripe(CLAUDE, 'Claude pide permiso', `${p.herramienta || 'Herramienta'}${p.proyecto ? ' · ' + p.proyecto : ''}\n${String(p.resumen || '').slice(0, 140)}`)
    if (!this.hasToken) s.note('Falta el token en los ajustes de la app Zepp para responder')
    s.card('Permitir', null, { bg: C.primary, fg: C.onPrimary, onClick: () => this.answer(p.id, true) })
    s.card('Denegar', null, { bg: C.variant, onClick: () => this.answer(p.id, false) })
  }
  ```
- **Propuesta:** (1) Redibujar en `load()` solo si cambiaron los datos relevantes y, si hay permiso nuevo, requerir mantener presionado (`onLong`) para «Permitir» (o mostrar un estado «Enviando…» bloqueando ambos botones durante `this.answering`); (2) ocultar o desactivar los botones si `!this.hasToken`; (3) añadir `'…'` cuando `resumen.length > 140`.

---

### 7. Tarjeta MI y Metro: recargas sin deshacer/edición, y empezar viaje sobre otro cobra doble y deja la alarma anterior viva
- **ID:** `E1` (y `E4`, `E2`)
- **Severidad:** Alta
- **Dónde:** [card.js](../../zepp/jjas-tools/page/card.js#L42-L45), [trip.js (lógica)](../../zepp/jjas-tools/utils/trip.js#L24-L29) y [trip.js (lógica)](../../zepp/jjas-tools/utils/trip.js#L55-L73) — Metro CDMX · Tarjeta MI y viaje.
- **Qué vive el usuario:** Un toque accidental en `+$50.00` o `+$100.00` suma el monto sin confirmación, borra `lastCharge` y no existe forma de deshacerlo ni corregir el saldo manualmente en el reloj (`setManual` nunca se usa en la UI), dejando el saldo inflado hasta volver a pasar la tarjeta por NFC. Por otro lado, si el usuario empieza una ruta nueva estando otro viaje activo, `startTrip()` cobra otros $5 y no cancela la alarma previa (pasa `alarm: 0` a `schedule()`), por lo que el reloj vibrará después por el viaje viejo.
- **Evidencia:**
  ```js
  export function recharge(cents) {
    const c = store.card()
    store.setCard({ ...c, cents: Math.max(0, c.cents) + cents, lastCharge: 0 })
  }
  ```
  ```js
  export function startTrip(r) {
    const res = charge(FARES.metro)
    store.setLast([r.from, r.to])
    store.setTrip(schedule({ from: r.from, to: r.to, pos: 0, alarm: 0 }))
    return res
  }
  ```
- **Propuesta:** En `startTrip()`, cancelar cualquier alarma del `store.trip()` previo antes de sobrescribirlo (y si ya había un viaje en curso, avisar o evitar cobrar otro boleto automáticamente). En `card.js`, guardar `lastDelta` con signo (positivo para cobro, negativo para recarga) para que «Deshacer último movimiento» revierta también recargas accidentales.

---

### 8. En Gym, el botón «Hecha» cae abajo del pliegue con nombres largos y la alarma de descanso no muestra «¡A la siguiente serie!»
- **ID:** `U1` (y `U4`)
- **Severidad:** Media
- **Dónde:** [gymset.js](../../zepp/jjas-tools/page/gymset.js#L23-L25) y [gymset.js](../../zepp/jjas-tools/page/gymset.js#L95-L116) — Gym · Pantalla de serie.
- **Qué vive el usuario:** Con ejercicios de 2 líneas (frecuentes en español), `title` (~120 px) + `note` (~66 px) + `live` vacío sin descanso (56 px) + dos steppers (208 px) suman ~450 px, dejando la tarjeta principal «Hecha» (95 px) parcialmente cortada abajo de los 514 px (**sin verificar en pantalla**). Al completar las series del plan, «Hecha» sigue destacada arriba y «Siguiente ejercicio» queda fuera de pantalla, induciendo a registrar series extra por error. Además, cuando el descanso termina con pantalla apagada y la alarma abre `page/gymset?descanso`, `stopRest()` limpia el estado antes de `tick()` y el mensaje visual queda vacío.
- **Evidencia:**
  ```js
  if (this.alert) { stopRest(); bigBuzz() }
  this.draw()
  this.tick()
  ```
  ```js
  this.rest = s.live('', 34, C.warn)
  const setW = s.stepper(...)
  const setR = s.stepper(...)
  s.card('Hecha', `Descanso ${fmtClock(ex.descanso || 90)}`, ...)
  ```
- **Propuesta:** Reservar el renglón `this.rest` solo cuando `restLeft() > 0` o `this.alert` (pintando `'¡A la siguiente serie!'` en `C.primary` si `this.alert`); reducir la altura de `stepper` de 96 a 80 px; y cuando `did.length >= ex.series.length` y haya `nextIdx >= 0`, colocar «Siguiente: …» arriba con estilo `C.primary`.

---

### 9. En el Metro, la alarma «Bajas en la siguiente» contradice el contador de la pantalla
- **ID:** `U4` (y `E4`)
- **Severidad:** Media
- **Dónde:** [trip.js (pantalla)](../../zepp/jjas-tools/page/trip.js#L14-L18) y [trip.js (pantalla)](../../zepp/jjas-tools/page/trip.js#L39-L40) — Metro CDMX · Alerta de bajada por tiempo.
- **Qué vive el usuario:** Si viaja sin ir tocando «Llegué a la siguiente» (normal con una mano en un vagón lleno), al sonar la alarma por tiempo aparece un toast fugaz «Bajas en la siguiente: X», pero la pantalla debajo sigue mostrando «Faltan 5 · 0 de 5 estaciones». Si mira la muñeca tres segundos después o al sacar el reloj de la manga, el toast ya desapareció y la pantalla lo engaña haciéndole creer que faltan 5 estaciones.
- **Evidencia:**
  ```js
  if (this.alert) {
    bigBuzz()
    const r = currentRoute()
    if (r) toast(`Bajas en la siguiente: ${r.to}`)
  }
  ...
  s.info(`Faltan ${left}`, `${t.pos} de ${stops.length} estaciones`)
  ```
- **Propuesta:** Cuando `this.alert` sea verdadero, pintar un bloque destacado arriba (`s.info('¡Bajas en la siguiente!', `${r.to} · aviso por tiempo`, C.warn)`) que permanezca visible hasta que el usuario avance o termine el viaje.

---

### 10. Carátula M3 Expressive: cifras de ≥3 dígitos se desbordan o recortan en los espacios `left` y `burst`
- **ID:** `U3` (y `C3`)
- **Severidad:** Media
- **Dónde:** [gen.py](../../zepp/caratula/design/gen.py#L45-L51), [watchface/index.js](../../zepp/caratula/watchface/index.js#L47-L60) y [watchface/index.js](../../zepp/caratula/watchface/index.js#L88-L95) — Carátula · Espacios editables.
- **Qué vive el usuario:** El editor permite poner cualquiera de los 8 datos (pasos, distancia `km`, batería `100%`, calorías) en todos los espacios. En `left` (114×60 px, horizontal con ícono de 28 px), el área del número queda en solo **56 px** (`114 - 18 - 28 - 12`) con fuente de 30 px: incluso su valor por defecto (ritmo cardíaco) al superar 100 lpm entrenando en el gym o en la bici roza o rebasa los 56 px. En `burst` (74×74 px, diámetro interior útil ~58 px), cualquier cifra de 3–5 caracteres sobresale de la figura clara hacia el fondo negro, donde el texto oscuro pierde contraste (**sin verificar en pantalla**). Además, en modo edición de `left`, `tips_x` cae en `x = -6` (recortado en el borde izquierdo).
- **Evidencia:**
  ```python
  'left': dict(box=(LX, 414, 114, 60), shape='pill', size=30, icon=28, layout='h'),
  'burst': dict(box=(140, 406, 74, 74), shape='burst', size=26, icon=20, layout='v'),
  ```
  ```js
  num(x + 18 + cfg.icon, y + (h - cfg.num_h) / 2, w - 18 - cfg.icon - 12)
  ```
- **Propuesta:** Reducir el tamaño de fuente de `left` (24–26 px) y `burst` (20–22 px) y el margen izquierdo de `left` (`12` en vez de `18`), limitar las `optional_types` de `burst` a métricas cortas (`uv`, `temp`, `bat`, `hum`, `heart`), y fijar `tips_x = Math.max(-x + 4, Math.round((w + 8 - 170) / 2))`.

---

### 11. Errores poco claros sin app del teléfono y texto engañoso en Ajustes para Gym
- **ID:** `E3` (y `T3`, `E4`)
- **Severidad:** Media
- **Dónde:** [card.js](../../zepp/jjas-tools/page/card.js#L29-L31), [trip.js (lógica)](../../zepp/jjas-tools/utils/trip.js#L40-L47), [bike.js (pantalla)](../../zepp/jjas-tools/page/bike.js#L91-L98), [setting/index.js](../../zepp/jjas-tools/setting/index.js#L18-L20) y [app-side/index.js](../../zepp/jjas-tools/app-side/index.js#L47-L51) — Sincronización reloj–teléfono–PC.
- **Qué vive el usuario:** (1) En Tarjeta MI, «Actualizar desde el teléfono» no muestra «Actualizando…» y si la app Android fue cerrada por el sistema (sin `BalanceServer`) dice `'Sin lectura nueva: acerca la tarjeta al teléfono'` en lugar de pedir abrir JJAS Tools en el teléfono. (2) En Bici, el aviso de app cerrada o falta de permiso de Health Connect queda al fondo de la pantalla (~1000 px abajo), invisible al abrir, y la petición inicial salta el scroll al terminar. (3) En Ajustes de Zepp, la pantalla se titula «Koala y agentes» y dice que el token es «Solo para aprobar permisos», pero Gym también lo exige (`/api/gym/hoy` devuelve 403 → `'Token incorrecto'`), además de mostrar rutas/jerga técnica (`monitor_cel`, `~/.claude/koala/reloj-token`).
- **Evidencia:**
  ```js
  refreshBalance(this).then((ok) => { toast(ok ? 'Saldo actualizado' : 'Sin lectura nueva: acerca la tarjeta al teléfono'); this.draw() })
  ```
  ```js
  field('Token del reloj', 'token', '8 letras', 'El de ~/.claude/koala/reloj-token en la PC. Solo para aprobar permisos; se queda en el teléfono.')
  ```
- **Propuesta:** Hacer que `refreshBalance` distinga `'offline'` (`'Abre JJAS Tools en el teléfono'`) de `'same'`/`'expired'` y deshabilite el botón con `'Actualizando…'`; en `bike.js`, mostrar los errores `sin_app`/`sin_permiso` arriba y solo redibujar al llegar rodadas nuevas o al cambiar estado; en `setting/index.js`, indicar que dirección y token sirven para **Koala y Gym** en lenguaje llano.

---

### 12. Fricción de navegación: atrás desde «Ejercicios» cierra Gym, falta invertir ruta en Metro y «Empezar viaje» queda abajo
- **ID:** `N1` (y `N2`, `U1`)
- **Severidad:** Media
- **Dónde:** [gymset.js](../../zepp/jjas-tools/page/gymset.js#L134-L152), [metro.js](../../zepp/jjas-tools/page/metro.js#L16-L47) y [route.js](../../zepp/jjas-tools/page/route.js#L14-L37) — Gym y Metro CDMX.
- **Qué vive el usuario:** (1) Al abrir la lista de «Ejercicios» en Gym (`this.mode = 'list'`), no hay botón «Volver» y deslizar desde el borde izquierdo cierra todo `gymset` regresando a `page/gym`. (2) En Metro, no existe «Invertir origen ↔ destino» para el viaje de regreso; además, tras elegir Origen, `onResume()` redibuja y devuelve el scroll a `y = 0`, obligando a bajar más allá de los favoritos tres veces seguidas (Origen → Destino → Ver ruta). (3) En `page/route.js`, una ruta con 1–2 transbordos empuja «Empezar viaje» debajo de los 514 px, y tocar «☆ Guardar favorito» no redibuja el botón (invitando a tocarlo dos veces).
- **Evidencia:**
  ```js
  drawList() {
    ...
    s.title('Ejercicios')
    this.rest = s.live('', 30, C.warn)
    ses.r.ejercicios.forEach(...)
  }
  ```
  ```js
  s.card('☆ Guardar favorito', favs.length >= 3 ? 'Reemplaza al más viejo' : null, { bg: C.variant, onClick: () => {
    store.setFavs([...favs, [r.from, r.to]])
    toast('Favorito guardado')
  } })
  ```
- **Propuesta:** Añadir tarjeta `'‹ Volver a la serie'` al inicio de `drawList()`; agregar botón `'⇄ Invertir'` en `metro.js` (o en `route.js`) y mover `Empezar viaje` justo debajo del resumen `≈ X min` antes del desglose de tramos; en `route.js`, convertir `build()` en `draw()` para cambiar el botón a `'★ Guardado'` tras guardar el favorito.

---

### 13. Steppers sin háptica ni repetición al mantener, y cambiar la autonomía en Bici deja los demás datos desactualizados
- **ID:** `E4` (y `T2`, `T3`)
- **Severidad:** Media
- **Dónde:** [ui.js](../../zepp/jjas-tools/utils/ui.js#L118-L141) y [bike.js (pantalla)](../../zepp/jjas-tools/page/bike.js#L85-L88) — Gym (peso/reps) y Bici (autonomía).
- **Qué vive el usuario:** Al no haber corona en el Bip Max, ajustar un peso en el gym (p. ej. de 20 a 60 kg o de 30 a 90 lb) requiere más de 15 toques individuales sin vibración que confirme cada toque. En Bici, al mover la autonomía con `−` / `+`, solo cambia el número entre los botones: la nota justo encima (`Autonomía con la pila llena: 50 km`), el porcentaje arriba y los viajes restantes de cada ruta siguen mostrando el valor viejo hasta salir y volver a entrar.
- **Evidencia:**
  ```js
  s.note(`Autonomía con la pila llena: ${b.rangeKm} km`)
  const setR = s.stepper(`${b.rangeKm} km`,
    () => { const x = store.bike(); x.rangeKm = Math.max(5, x.rangeKm - 5); store.setBike(x); setR(`${x.rangeKm} km`) },
    () => { const x = store.bike(); x.rangeKm = Math.min(200, x.rangeKm + 5); store.setBike(x); setR(`${x.rangeKm} km`) })
  ```
- **Propuesta:** En `stepper()`, llamar `buzz()` en cada pulsación y añadir repetición automática cada ~180 ms al mantener presionado ≥400 ms. En `bike.js`, quitar el número duplicado de la nota (`'Autonomía con la pila llena'`) y redibujar la pantalla (o actualizar el encabezado y viajes restantes) al cambiar `rangeKm`.

---

### 14. Menú principal empuja la 4.ª herramienta fuera de pantalla y «Ordenar» rompe la convención de mantener presionado
- **ID:** `U1` (y `U2`, `N3`)
- **Severidad:** Baja
- **Dónde:** [page/index.js](../../zepp/jjas-tools/page/index.js#L20-L45) y [tools.js](../../zepp/jjas-tools/utils/tools.js#L3-L8) — Menú principal y ordenar herramientas.
- **Qué vive el usuario:** Los subtítulos largos se parten en 2 líneas (`~125 px` por tarjeta), así que las 4 herramientas ocupan ~610 px y «Bici» queda cortada debajo de los 514 px (**sin verificar en pantalla**), obligando a hacer scroll incluso con solo 4 opciones. En «Ordenar», mantener presionado baja el elemento (contradiciendo la regla de toda la app donde mantener = acción destructiva) y deslizar atrás cierra la app en vez de salir de «Ordenar».
- **Evidencia:**
  ```js
  { id: 'metro', name: 'Metro CDMX', sub: 'Rutas, viaje con aviso al bajar y Tarjeta MI', url: 'page/metro' },
  ...
  s.note('Toca para subir · mantén para bajar')
  ```
- **Propuesta:** Acortar cada subtítulo a ≤24 caracteres para que quepa en 1 línea (`'Rutas y Tarjeta MI'`, `'Estado y permisos'`, `'Rutina y descansos'`, `'Pila y rodadas'`) y las 4 tarjetas entren completas en 514 px; en «Ordenar», dejar solo toque simple («Toca para subir») y evitar usar `onLong` para acciones no destructivas.

---

### 15. `textHeight()` puede recortar textos largos al envolver por palabras y la Línea A tiene contraste justo
- **ID:** `U2` (y `C3`)
- **Severidad:** Baja
- **Dónde:** [ui.js](../../zepp/jjas-tools/utils/ui.js#L27-L31), [pick.js](../../zepp/jjas-tools/page/pick.js#L18-L19), [metro.js](../../zepp/jjas-tools/utils/metro.js#L95-L98) y [lines.js](../../zepp/jjas-tools/utils/lines.js#L12) — Constructor de pantallas y selector de Metro.
- **Qué vive el usuario:** `textHeight()` calcula renglones dividiendo caracteres totales por `perLine`, pero `ui.text_style.WRAP` salta por palabras completas; en tarjetas con nombres largos de estación o resúmenes de permisos de Claude, el renglón extra queda recortado arriba y abajo (**sin verificar en pantalla**). En el selector de líneas del Metro, `onColor(0xBA68C8)` elige texto blanco sobre el lila claro de la Línea A (contraste ~3.7:1, bajo en movimiento).
- **Evidencia:**
  ```js
  const perLine = Math.max(1, Math.floor(w / (size * 0.55)))
  const lines = String(text).split('\n').reduce((a, l) => a + Math.max(1, Math.ceil(l.length / perLine)), 0)
  ```
  ```js
  return 0.2126 * r + 0.7152 * g + 0.0722 * b > 140 ? 0x000000 : 0xffffff
  ```
- **Propuesta:** Simular el corte por espacios en `textHeight()` (agrupando palabras hasta `perLine`) y bajar el umbral de `onColor()` de `140` a `125` para que la Línea A use texto negro legible.

---

## Bien hecho

1. **Carátula pensada para manga larga o chamarra** ([watchface/index.js](../../zepp/caratula/watchface/index.js#L144-L154), [layout.js](../../zepp/caratula/watchface/layout.js#L5-L20)): hora en dos renglones grandes con dígitos tabulares, fecha y dos espacios (`wide`, `right`) alineados en la mitad derecha (`x ≥ 226`), más cálculo astronómico local de amanecer/atardecer ([sun.js](../../zepp/caratula/watchface/sun.js)) cuando no hay clima del teléfono.
2. **Uso real sin conexión ni PC** ([utils/metro.js](../../zepp/jjas-tools/utils/metro.js), [utils/gym.js](../../zepp/jjas-tools/utils/gym.js#L81-L92), [utils/bike.js](../../zepp/jjas-tools/utils/bike.js)): rutas del Metro 100 % offline, repetición automática del ciclo semanal de KeepStrong sin PC y cálculo completo de autonomía de la bici directo en el reloj.
3. **Avisos clave con pantalla apagada y jerarquía de trasbordo** ([trip.js](../../zepp/jjas-tools/page/trip.js#L54-L59), [gymwatch.js](../../zepp/jjas-tools/utils/gymwatch.js#L8-L13)): uso de `@zos/alarm` (`store: true`) para vibrar al terminar el descanso o al acercarse la estación de bajada, priorizando siempre el mensaje de cambio de línea sobre «Bajas en la siguiente».
4. **Identidad visual consistente y alto contraste sobre negro AMOLED** ([ui.js](../../zepp/jjas-tools/utils/ui.js#L15-L24), [gymsum.js](../../zepp/jjas-tools/page/gymsum.js#L18-L21)): tarjetas grandes (`≥ 88 px`), un solo sistema de roles de color en las cuatro herramientas y resumen de gym que agrupa series repetidas y resalta en ámbar solo lo que cambió frente al plan.
5. **Conversión limpia entre kg y lb y separación de credenciales** ([utils/gym.js](../../zepp/jjas-tools/utils/gym.js#L11-L43), [app-side/index.js](../../zepp/jjas-tools/app-side/index.js#L13-L27)): conserva los kg reales junto con las lb de la máquina (con tolerancia de redondeo en `samePlan`) y mantiene el token únicamente en el servicio del teléfono.
