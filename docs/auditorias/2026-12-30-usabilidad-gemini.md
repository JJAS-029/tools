# Auditoría de usabilidad y errores (Gemini, solo lectura) — 2026-12-30


## Qué se corrigió (Claude, mismo día)

| # | Estado | Qué se hizo |
|---|---|---|
| 1 | Corregido | El botón `+` queda arriba de la barra inferior; la lista deja espacio al final. |
| 2 | Corregido | Lo que cambias en cada tarjeta de la revisión se guarda en la lista: el scroll y «Guardar todos» lo respetan. |
| 3 | Corregido | Tocar un movimiento lo abre para editarlo (mismo id) y tiene «Borrar este movimiento» con confirmación (`MoneyDb.deleteTx`). |
| 4 | Corregido | Los eventos de todo el día se comparan con su fecha en UTC. |
| 5 | Corregido | «Ver todas (+N)» en cuentas y categorías al agregar y al revisar; la elegida siempre se ve. |
| 6 | Corregido | Crédito con saldo a favor (interruptor «Es deuda»), el negativo se ajusta al cambiar de tipo y no se guarda si el monto no se entiende. |
| 7 | Corregido | Reimportar solo trae de nuevo el saldo inicial de cuentas que ya tenías; lo que cambiaste se queda. Pide confirmación si ya hay datos. |
| 8 | Corregido en parte | El resumen se recalcula fuera del hilo de la pantalla; `balanceByMonth` en una sola pasada (con prueba). **Pendiente:** conservar el estado al cambiar de pestaña. |
| 9 | Corregido | Palabras de anuncio seguro (aprovecha, ganaste, sorteo…) siempre fuera; las ambiguas (MSI, cashback, rendimiento) pasan si el aviso dice que ocurrió (compraste, recibiste…). Interruptor de captura aparte. |
| 10 | Corregido | `lowSwitches.length = 0` en `build()`. |
| 11 | Corregido | `bike.js` y `card.js` no dibujan después de salir. |
| 12 | Pendiente | Que «Hoy» tome el gasto de Dinero. |
| 13 | Corregido | El monto salta «saldo/disponible/límite»; el comercio busca primero «en …»; pagar tu tarjeta no cuenta como gasto; nombres vacíos no adivinan cuenta. Con pruebas. |
| 14 | Corregido | Transferencia a la misma cuenta bloqueada, «📅 Otro día» con calendario, márgenes de barra del sistema y teclado, tope al monto. |
| 15 | Pendiente | Doble conteo de rodadas manuales. |
| 16 | Corregido en parte | «Ver más» de 400 en 400. Búsqueda y filtros pendientes. |
| 17 | Corregido | El promedio no cuenta el mes en curso; el signo de «Tu ahorro»; una categoría existente ya no cambia de tipo y cada bloque suma solo su tipo. |
| 18 | Corregido en parte | Pestañas con scroll horizontal y chips de aire/UV que bajan de renglón; áreas táctiles más grandes en ✕ y 👁. Etiquetas de accesibilidad pendientes. |
| 19 | Corregido en parte | Hilo de ubicación, hora sin dato ya no tira el pronóstico, mensaje distinto sin internet, horas con «h». Lo de `ON_RESUME` en Ajustes pendiente. |
| 20–21 | Pendiente | Cola de voz y textos de antigüedad del reloj (solo el «Cel +» viejo del widget se corrigió). |
| 22 | Corregido en parte | Sin pila ya no dice «Se acaba hoy». |
| 23 | Pendiente | Carátula: etiqueta bajo el fondo rosa. |
| 24 | Corregido en parte | El reloj dice «Al Día» en ayudas y errores. Redacción hablada pendiente. |
| 25 | Corregido | Pila del cel validada 0–100, transferencias con destino 0 no abonan $0, el resumen se reprograma al cambiar hora o zona. |

### Hallazgos (25)

#### 1. [ALTA] El botón `+` de «Dinero» queda tapado por la barra inferior de navegación
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt:238-241](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt#L238-L241) y [phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt:66-84](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L66-L84)
- **Qué pasa**: Al entrar a la pestaña «Dinero», el botón flotante `+` para agregar un movimiento manual queda completamente detrás de la barra inferior («Hoy / Dinero / Movilidad / Ajustes»). Al intentar tocarlo, se abre «Ajustes» porque la barra se dibuja después en el `Box` y ocupa ~90–114 dp desde el borde inferior (barra + `navigationBarsPadding()`), mientras `+` está entre 18 dp y 80 dp del borde inferior.
- **Por qué**:
  ```kotlin
  // MoneyScreen.kt:238 (sin navigationBarsPadding ni espacio para la barra inferior)
  Box(Modifier.align(Alignment.BottomEnd).padding(18.dp).size(62.dp)...)
  ```
- **Mitigación proporcionada**: Usar un `Scaffold(bottomBar = ...)` en `HomeScreen` pasando el `PaddingValues` a cada pestaña, o agregar `.navigationBarsPadding().padding(end = 18.dp, bottom = 86.dp)` al botón `+`.

#### 2. [ALTA] En la revisión nocturna, «Guardar todos como están» descarta todas tus correcciones
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt:568-616](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt#L568-L616)
- **Qué pasa**: Si corriges la cuenta, la categoría o el tipo (Gasto/Ingreso) en varias tarjetas de «¿Están bien estos?» y luego tocas el botón verde inferior «Guardar todos como están», la app ignora tus cambios y guarda las sugerencias originales. Además, si un movimiento no tenía cuenta sugerida y la elegiste en su tarjeta, el botón verde ni siquiera lo incluye; y al hacer scroll en la lista, `remember(p.id)` pierde las selecciones cuando una tarjeta sale de pantalla.
- **Por qué**:
  ```kotlin
  items(items, key = { it.id }) { p ->
      var acc by remember(p.id) { mutableStateOf(p.account) } // estado local, no actualiza `items`
      ...
  }
  val ready = items.filter { it.account != null }
  ... .clickable { ready.forEach { MoneyDb.confirm(ctx, it, it.account!!, it.category, it.type) } }
  ```
- **Mitigación proporcionada**: Elevar el estado editado al listado `items` (actualizando `items` con `p.copy(account = ..., category = ..., type = ...)` en cada toque) para que tanto el scroll como el botón «Guardar todos» conserven tus correcciones.

#### 3. [ALTA] No existe forma de editar ni borrar un movimiento ya guardado
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt:265-282](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt#L265-L282) y [phone/app/src/main/java/com/jjas/tools/phone/money/MoneyDb.kt:113-130](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyDb.kt#L113-L130)
- **Qué pasa**: Si te equivocas de monto (p. ej. `$1,500` en vez de `$150`), de cuenta, de categoría, o confirmas un aviso duplicado del banco, no hay manera en la app de corregir o eliminar ese movimiento: `TxRow` no es clicable y `MoneyDb` ni siquiera tiene un método `deleteTx`. El error queda permanente en los totales del mes y en las gráficas.
- **Por qué**:
  ```kotlin
  // MoneyScreen.kt:272 — sin clickable ni diálogo de edición/borrado
  Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { ... }
  ```
- **Mitigación proporcionada**: Agregar `deleteTx(id: String)` en `MoneyDb` y permitir tocar cualquier `TxRow` para abrir `AddTxDialog` precargado en modo edición con opción de eliminar (con confirmación o deshacer).

#### 4. [ALTA] En México (UTC−6), la agenda de «Hoy» incluye los eventos de todo el día de mañana
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/brief/Brief.kt:257-276](../../phone/app/src/main/java/com/jjas/tools/phone/brief/Brief.kt#L257-L276)
- **Qué pasa**: En Android (`CalendarContract.Instances`), los eventos `allDay = 1` (cumpleaños, días festivos) se guardan en medianoche **UTC** (`00:00Z`). En México (UTC−6), la ventana de consulta de «hoy» va de `06:00Z` de hoy a `06:00Z` de mañana. Como el evento de todo el día de **mañana** empieza a las `00:00Z` de mañana (18:00 hora CDMX de hoy), cae dentro del rango y aparece como si fuera hoy (p. ej. el 31 de diciembre muestra «Año Nuevo» en la agenda de hoy).
- **Por qué**:
  ```kotlin
  val from = day.atStartOfDay(zone).toInstant().toEpochMilli() // 06:00Z en México
  val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() // 06:00Z mañana
  ...
  val text = if (allDay) title else { ... } // nunca valida que `begin` UTC sea `day`
  ```
- **Mitigación proporcionada**: Para eventos `allDay`, verificar que su fecha en UTC coincida con `day` (`Instant.ofEpochMilli(begin).atZone(ZoneOffset.UTC).toLocalDate() <= day` y `end > dayUtcStart`), o consultar `Instances.CONTENT_BY_DAY_URI` usando días julianos.

#### 5. [ALTA] Cuentas y categorías más allá del tope (8–12) quedan inaccesibles al agregar o revisar
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt:481-492](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt#L481-L492) y [MoneyScreen.kt:588-593](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt#L588-L593)
- **Qué pasa**: `AddTxDialog` corta silenciosamente la lista a 10 cuentas y 12 categorías; `ReviewDialog` la corta a 8 cuentas y 10 categorías. El propio proyecto tiene 12 bancos en `BankNotes.BANKS` (más efectivo/ahorro/tarjetas) y ~39 íconos de categoría importados de Gestor de gastos. Además, como se ordena por uso reciente, una **cuenta o categoría recién creada** (0 movimientos) queda al final y no se puede elegir para registrar su primer movimiento.
- **Por qué**:
  ```kotlin
  accSorted.take(10).forEach { ... } // AddTxDialog:481
  cats.take(12).forEach { ... }      // AddTxDialog:491
  accounts.sortedByDescending { it.id == acc }.take(8).forEach { ... } // ReviewDialog:588
  ```
- **Mitigación proporcionada**: Mostrar un botón «Ver todas (+N)» expandible (o mostrar todas dentro del contenedor con scroll que ya tienen los diálogos) sin recortar silenciosamente.

#### 6. [ALTA] `AccountDialog` invierte saldos positivos de crédito, deja `neg` atascado y silencia montos inválidos como `$0`
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt:398-441](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt#L398-L441)
- **Qué pasa**: Tres fallas de saldo en el diálogo de cuenta:
  1. Si editas una tarjeta de crédito que tiene saldo a favor (`+$500`, p. ej. por un reembolso) solo para cambiarle nombre o color, al guardar fuerza `-it` y convierte `+$500` en `-$500` (error de `$1,000`).
  2. Si tocas la píldora «Crédito» (`neg = true`) y luego cambias a «Débito» o «Ahorro», el interruptor «Está en negativo» se queda prendido y guarda el saldo de tu cuenta de débito en negativo.
  3. Si por error tecleas dos puntos (`12..5` o `.`), `evalCents(bal)` devuelve `null` y `(evalCents(bal) ?: 0)` reinicia el saldo de tu cuenta a `$0.00` sin avisar.
- **Por qué**:
  ```kotlin
  KINDS.forEach { (k, s) -> Pill(s, kind == k) { kind = k; if (k == "credit") neg = true } }
  ...
  val want = (evalCents(bal) ?: 0).let { if (neg || kind == "credit") -it else it }
  ```
- **Mitigación proporcionada**: Al cambiar de «Crédito» a otro tipo, restablecer `neg = false` si antes no estaba negativo; permitir saldo a favor en crédito (con el mismo interruptor o signo explícito); y deshabilitar «Guardar» cuando `bal.isNotBlank() && evalCents(bal) == null`.

#### 7. [ALTA] Reimportar un respaldo `.mmbackup` sobrescribe tus ajustes de cuentas/categorías y saldos iniciales
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/money/MoneyDb.kt:97-111](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyDb.kt#L97-L111) y [MyFinanceImport.kt:88-90](../../phone/app/src/main/java/com/jjas/tools/phone/money/MyFinanceImport.kt#L88-L90)
- **Qué pasa**: `ImportCard` (visible siempre en «Ajustes» sin diálogo de confirmación) afirma: *«Si importas otra vez, se reemplaza lo importado; lo que agregaste aquí se queda»*. Sin embargo, `replaceImport` usa `CONFLICT_REPLACE` en `account` y `category`: si habías marcado cuentas como «Ahorro» (como pide Gráficas), cambiado «Cuenta en el total», editado límites mensuales o ajustado el saldo de hoy (`opening`), todo se sobrescribe con los valores del respaldo. Además, si ya registraste movimientos manuales/banco en Al Día que también están en el respaldo nuevo, quedan duplicados.
- **Por qué**:
  ```kotlin
  for (a in d.accounts) db.insertWithOnConflict("account", null, ContentValues().apply { ... }, SQLiteDatabase.CONFLICT_REPLACE)
  ```
- **Mitigación proporcionada**: Mostrar confirmación antes de reimportar cuando ya existen datos, y al reimportar preservar campos editados localmente (`kind`, `in_total`, `archived`, `limit_cents`) o advertir explícitamente qué se reemplazará.

#### 8. [ALTA] Con ~6,000 movimientos, SQLite y cálculos corren en el hilo de UI y todo se recarga al cambiar de pestaña
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt:199](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt#L199), [251-253](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt#L251-L253), [515-518](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt#L515-L518), [696](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt#L696); [Logic.kt:82-87](../../phone/app/src/main/java/com/jjas/tools/phone/money/Logic.kt#L82-L87); [HomeScreen.kt:67-73](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L67-L73)
- **Qué pasa**:
  1. Tocar el ojo en una cuenta, guardar/confirmar un movimiento o cerrar `AccountDialog`/`ReviewDialog` llama a `MoneyDb.refresh(ctx)` **en el hilo principal**, que vuelve a leer los ~6,000 movimientos completos de SQLite y recalcular `balances()`, y luego `version++` los vuelve a leer una segunda vez en `Dispatchers.IO`.
  2. Al abrir «Gráficas» o cambiar a «12 meses», `Logic.balanceByMonth` corre en el hilo principal y filtra los ~6,000 movimientos 12 veces (~72,000 iteraciones y ~144,000 subcadenas `date.take(7)`), provocando tirones visibles.
  3. En `HomeScreen`, `when (tab)` destruye el estado al cambiar de pestaña: cada ida y vuelta entre «Hoy» y «Dinero» vuelve a cargar los ~6,000 movimientos desde SQLite y vuelve a pedir clima/Health Connect/Calendario desde cero (además de perder la subpestaña y el scroll).
- **Por qué**:
  ```kotlin
  // Logic.kt:84 — O(N × M) en el hilo principal
  return yms.map { ym ->
      val upTo = txs.filter { it.date.take(7) <= ym }
      ym to balances(sel, upTo).filterKeys { it in accountIds }.values.sum()
  }
  ```
- **Mitigación proporcionada**: Mover todas las escrituras y `MoneyDb.refresh` a `Dispatchers.IO` (o calcular saldos en SQL con `SUM`/`GROUP BY` en lugar de traer 6,000 filas); calcular `balanceByMonth` en una sola pasada acumulativa por mes; y elevar el estado de `TodayScreen` y `MoneyScreen` fuera del `when (tab)` (o a un `ViewModel`/repositorio en memoria).

#### 9. [ALTA] `BankNotes.PROMO` bloquea compras a MSI, rendimientos y `cashback`, y sigue capturando con el interruptor apagado
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/voice/BankNotes.kt:47-65](../../phone/app/src/main/java/com/jjas/tools/phone/voice/BankNotes.kt#L47-L65), [Logic.kt:16](../../phone/app/src/main/java/com/jjas/tools/phone/money/Logic.kt#L16) y [HomeScreen.kt:245](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L245)
- **Qué pasa**:
  1. `onPosted` filtra primero con `spoken()`, donde `PROMO` incluye `"cashback"`, `"meses sin intereses"`, `"msi"`, `"rendimiento"` y `"descuento"`. Por eso una compra real a MSI (*«Compra por $3,600 a 6 meses sin intereses»*), un abono de cashback (pese a que `Logic.IN` sí incluye `"cashback"`) o rendimientos de Nu/Finsus/Mercado Pago se descartan antes de llegar a `MoneyDb.capture` y `Brief.onBank`.
  2. Apagar el interruptor «Movimientos del banco» en Ajustes solo apaga la lectura por voz, pero sigue guardando avisos en `Brief` y en `MoneyDb` (`pending`), mientras el texto en Ajustes todavía dice incorrectamente *«Solo se guarda el total gastado del día»* (ya también guarda comercio, monto y texto del aviso en `aldia.db`).
- **Por qué**:
  ```kotlin
  // BankNotes.kt:48-53
  val say = spoken(bank, title, text) ?: return // PROMO bloquea "cashback", "msi", "rendimiento"
  runCatching { Brief.onBank(ctx, pkg, title, text, now) }
  MoneyDb.capture(ctx, pkg, bank, title, text, now)
  if (!enabled) return
  ```
- **Mitigación proporcionada**: Evaluar verbos de movimiento real antes que palabras promocionales ambiguas (o separar el filtro de captura del de voz) y actualizar la tarjeta en Ajustes para reflejar con claridad qué controla el interruptor y qué se guarda localmente.

#### 10. [MEDIA] En la carátula, `lowSwitches` no se reinicia en `build()` y rompe el cambio a rosa con batería baja
- **Archivo:línea**: [zepp/caratula/watchface/index.js:49](../../zepp/caratula/watchface/index.js#L49), [134](../../zepp/caratula/watchface/index.js#L134), [241](../../zepp/caratula/watchface/index.js#L241)
- **Qué pasa**: `lowSwitches` está declarado a nivel de módulo y nunca se vacía al iniciar `build()`. Si Zepp OS vuelve a ejecutar `build()` dentro del mismo contexto JS (p. ej. al editar complicaciones/temas), los callbacks anteriores apuntan a widgets destruidos; al dispararse `onBattery`, el primer callback viejo lanza una excepción que el `try/catch` captura, abortando el `forEach` antes de ejecutar los callbacks nuevos.
- **Por qué**:
  ```js
  const lowSwitches = [] // nunca se limpia en build()
  ...
  this.onBattery = () => { try { const lv = this.B.current; lowSwitches.forEach((f) => f(lv)) } catch (e) {} }
  ```
- **Mitigación proporcionada**: Hacer `lowSwitches.length = 0` al inicio de `build()` (y también en `onDestroy()`).

#### 11. [MEDIA] `page/bike.js` y `page/card.js` intentan redibujar la pantalla después de salir de la página
- **Archivo:línea**: [zepp/jjas-tools/page/bike.js:35, 63-84](../../zepp/jjas-tools/page/bike.js#L35-L84) y [zepp/jjas-tools/page/card.js:21, 35](../../zepp/jjas-tools/page/card.js#L21-L35)
- **Qué pasa**: A diferencia de `page/index.js` y `page/voice.js` (que usan `this.dead = true` en `onDestroy()`), si abres «Bici» o «Tarjeta MI» y sales antes de que termine la petición HTTP (timeout de hasta 15 s), al resolverse o fallar se ejecuta `this.draw()` (creando widgets y llamando a `scrollTo`) sobre una página ya destruida.
- **Por qué**:
  ```js
  // page/bike.js:83 — sin `if (!this.dead)`
  .catch(() => { this.sync = 'sin_app' })
  .then(() => this.draw())
  ```
- **Mitigación proporcionada**: Establecer `this.dead = true` en `onDestroy()` y comprobar `if (!this.dead)` antes de llamar a `this.draw()` o `toast(...)` en los callbacks asíncronos.

#### 12. [MEDIA] El gasto de «Hoy» no coincide con «Dinero» y se detiene en silencio si apagas el resumen
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/brief/Brief.kt:135-149](../../phone/app/src/main/java/com/jjas/tools/phone/brief/Brief.kt#L135-L149) y [TodayActivity.kt:313-336](../../phone/app/src/main/java/com/jjas/tools/phone/brief/TodayActivity.kt#L313-L336)
- **Qué pasa**: La tarjeta «Dinero» de la pantalla «Hoy» lee únicamente `spendCents`/`spendDays` (avisos crudos del banco en SharedPreferences), ignorando por completo `aldia.db`. Si registras gastos en efectivo en «Dinero» no aparecen en «Hoy»; si descartas en la revisión nocturna un aviso erróneo o un traspaso propio, «Hoy» lo sigue contando toda la semana. Además, si desactivas «Resumen del día» en Ajustes, `Brief.onBank` sale al inicio (`if (!enabled) return`) y la tarjeta de «Hoy» deja de sumar gastos sin explicación.
- **Por qué**:
  ```kotlin
  // Brief.kt:136
  if (!p.getBoolean("enabled", true)) return
  ```
- **Mitigación proporcionada**: Alimentar el gasto del día y de la semana de «Hoy» desde `MoneyDb` (movimientos confirmados + pendientes de tipo `out` de hoy/semana) para tener una sola fuente de verdad.

#### 13. [MEDIA] Avisos bancarios con dos montos, pagos a tarjeta o frases con `de`/`a` extraen datos equivocados
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/money/Logic.kt:20-48](../../phone/app/src/main/java/com/jjas/tools/phone/money/Logic.kt#L20-L48) y [BriefText.kt:182-193](../../phone/app/src/main/java/com/jjas/tools/phone/brief/BriefText.kt#L182-L193)
- **Qué pasa**:
  1. `AMOUNT.find(all)` toma siempre el **primer** `$` del aviso: si el banco dice *«Saldo disponible $15,000.00 tras compra de $120.00»*, registra un gasto de `$15,000`.
  2. `merchant()` busca `en|a|de` en el mismo orden: en *«Pago de servicios por $400 en CFE»* o *«Retiro de efectivo por $500 en ATM»*, captura `"servicios"` o `"efectivo"` como comercio (y aprende reglas `cat:servicios` / `cat:efectivo`) en vez de `CFE` o `ATM`.
  3. Un aviso de pago a tu propia tarjeta redactado como *«Pago de tu tarjeta de crédito por $5,000»* dispara `"pago de"` en `OUT` y se cuenta como gasto del día tanto en `BriefText.outCents` como en `Logic.bankMovement` (doble gasto).
  4. En `Logic.guessAccount` (línea 56), si alguna cuenta importada tuviera nombre vacío, `b.contains("")` daría verdadero para todos los bancos.
- **Por qué**:
  ```kotlin
  val m = AMOUNT.find(all) ?: return null
  val m = Regex("""(?i)\b(?:en|a|de)\s+([A-ZÁÉÍÓÚÑ0-9]...)""")
  ```
- **Mitigación proporcionada**: Priorizar `en ` sobre `a `/`de ` al extraer comercio (filtrando sustantivos genéricos como `efectivo`, `servicios`, `terceros`), preferir el monto cercano al verbo de movimiento si hay varios `$`, excluir `"pago de tu tarjeta"` / `"pago a tu tarjeta"` en ambos parsers y validar `it.name.isNotBlank()` en `guessAccount`.

#### 14. [MEDIA] `AddTxDialog` permite transferencias a la misma cuenta, no deja elegir fechas >2 días y los diálogos chocan con la barra del sistema
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt:468-518](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt#L468-L518) y [MoneyScreen.kt:560](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt#L560)
- **Qué pasa**:
  1. En «Transferencia», si eliges `De = Nu`, `A = Santander` y luego cambias `De = Santander`, `to` no se limpia: Santander desaparece de las opciones de destino pero sigue seleccionado internamente y «Guardar» crea una autotransferencia `Santander → Santander`.
  2. Solo hay 3 opciones de fecha («Hoy», «Ayer», «Antier»): es imposible registrar un gasto de hace 3 o más días.
  3. Tanto `AddTxDialog` como `ReviewDialog` son diálogos a pantalla completa con `.statusBarsPadding()` pero sin `.navigationBarsPadding()` ni `.imePadding()`, de modo que el botón «Guardar» / «Guardar todos como están» puede quedar encimado con la barra de navegación del sistema (edge-to-edge) y el teclado del sistema puede tapar el campo «Nota».
  4. En `evalCents` (línea 542), con 18 dígitos (`.take(24)` lo permite), `pesos * 100` desborda `Long` silenciosamente.
- **Por qué**:
  ```kotlin
  // MoneyScreen.kt:511 — falta `to != acc`
  val ok = amount != null && amount > 0 && acc != null && (type != "move" || to != null)
  ```
- **Mitigación proporcionada**: Limpiar `to = null` cuando `acc == to` (y exigir `to != acc` en `ok`), agregar una píldora «Otra fecha» con `DatePickerDialog`, añadir `.navigationBarsPadding().imePadding()` a ambos diálogos y limitar `pesos` a un máximo razonable (p. ej. `<= 1_000_000_000L`).

#### 15. [MEDIA] Doble conteo de rodadas manuales de la bici en el teléfono y el reloj oculta fallas de Health Connect
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/watch/WatchState.kt:71-81](../../phone/app/src/main/java/com/jjas/tools/phone/watch/WatchState.kt#L71-L81), [BalanceServer.kt:64-73](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L64-L73) y [zepp/jjas-tools/page/bike.js:71-79](../../zepp/jjas-tools/page/bike.js#L71-L79)
- **Qué pasa**:
  1. Si registras un viaje a mano en el reloj (`usedKm` ya lo incluye) y luego `RideSync` recibe la rodada real en Health Connect antes de que vuelvas a abrir «Bici» en el reloj, el ID de esa rodada aún no está en `seen`: `WatchState.bikeLeft` la suma como `extra`, descontándola **dos veces** (puede disparar un aviso falso de «Carga la bici» y mostrar menos batería en «Hoy»). Además, `WatchState` trunca el porcentaje con `.toInt()` mientras el reloj usa `Math.round`.
  2. Cuando `BalanceServer.rides` corre en segundo plano sin permiso `READ_HEALTH_DATA_IN_BACKGROUND` o expira el timeout de 8 s, devuelve `fresh: false` pero `access: true` (porque `refreshAccess` no verifica el permiso de fondo). `page/bike.js` ignora `body.fresh` y muestra *«Rodadas del reloj al día»* aunque la lectura haya fallado.
- **Por qué**:
  ```kotlin
  // WatchState.kt:79-80
  val extra = rides.filter { it.id !in seen && it.end > from && it.km >= 0.2 }.sumOf { it.km }
  val left = range - b.optDouble("usedKm", 0.0) - extra
  ```
- **Mitigación proporcionada**: Incluir en `/bici` los `ts` de los viajes manuales recientes (`m: 1`) para aplicar la misma ventana `±30 min` en `WatchState.bikeLeft`, usar `Math.round` para el `%` y mostrar un aviso en `page/bike.js` cuando `body.fresh === false`.

#### 16. [MEDIA] Con ~6,000 movimientos, el 93 % del historial es invisible en «Movimientos» y no hay búsqueda ni filtros
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt:164, 175](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt#L164-L175)
- **Qué pasa**: La pestaña «Movimientos» corta la lista a `st.txs.take(400)` y muestra una nota estática *«Mostrando los últimos 400 movimientos de 6000»*, sin botón para cargar más, sin selector de mes y sin filtro por cuenta, categoría o texto de nota. Si quieres revisar un movimiento de hace unos meses o los movimientos de una cuenta específica, no puedes hacerlo desde la app.
- **Por qué**:
  ```kotlin
  val byDay = st.txs.take(400).groupBy { it.date }
  if (st.txs.size > 400) item { Text("Mostrando los últimos 400 movimientos de ${st.txs.size}.", ...) }
  ```
- **Mitigación proporcionada**: Agregar un selector de mes (o paginación «Cargar 200 más») y un filtro rápido por cuenta/texto consultando directamente a SQLite (`MoneyDb.txs(from, to)` ya existe y tiene índice `tx_date`).

#### 17. [MEDIA] Detalles de cálculo y formato en «Gráficas» y «Categorías»
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt:215, 355, 658, 699](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt#L658-L705)
- **Qué pasa**:
  1. En «Lo que te quedó» (línea 658), `months.map { it.saved }.average().toLong()` incluye el **mes en curso incompleto**: al inicio del mes (p. ej. día 1 o 2 sin quincena todavía), el promedio mensual y la caída final de la gráfica se distorsionan artificialmente.
  2. En «Tu ahorro» (línea 699), `Text(m(now))` imprime `"$-500.00"` si el saldo es negativo (a diferencia del resto de la app que formatea `"−$500.00"`).
  3. En `CategoryDialog` (línea 355), se permite cambiar una categoría existente entre «Gasto» e «Ingreso», pero sus movimientos previos conservan su `tx.type` original; en la pestaña «Categorías» (línea 215), `monthTx.filter { it.category == k.id }` suma movimientos `out` bajo el bloque «Ingresos» contradiciendo el encabezado del mes.
- **Por qué**:
  ```kotlin
  val avg = months.map { it.saved }.average().toLong() // incluye mes actual incompleto
  Text(m(now), ...) // BriefText.money(-50000) -> "$-500.00"
  ```
- **Mitigación proporcionada**: Excluir el mes en curso del cálculo del promedio (o aclararlo), usar `(if (now < 0) "−" else "") + m(Math.abs(now))` en «Tu ahorro» y bloquear el cambio de tipo al editar una categoría existente (o filtrar `it.type == type && it.category == k.id`).

#### 18. [MEDIA] Accesibilidad y desbordamiento con fuentes grandes en píldoras, chips y controles sin etiqueta
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt:158, 198, 238, 365, 417, 471, 565](../../phone/app/src/main/java/com/jjas/tools/phone/money/MoneyScreen.kt#L158-L241), [TodayActivity.kt:175](../../phone/app/src/main/java/com/jjas/tools/phone/brief/TodayActivity.kt#L175) y [HomeScreen.kt:75-83](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L75-L83)
- **Qué pasa**:
  1. Las 4 píldoras («Movimientos», «Cuentas», «Categorías», «Gráficas») están en un `Row` sin `horizontalScroll` ni `softWrap = false`: en pantallas de 360 dp o con escala de fuente ≥1.15×, «Gráficas» se parte en dos líneas o se recorta. Lo mismo ocurre en `TodayActivity.kt:175` cuando el chip de aire es largo (*«Aire mala para sensibles · 135»*) junto al chip de UV.
  2. Múltiples controles interactivos usan `Text(...).clickable` con emojis/símbolos sin `contentDescription` ni `Role.Button` (`"👁"`/`"🚫"`, `"+"`, `"✕"`, `"⌫"`, barra inferior con emojis) y áreas táctiles menores a 48 dp (círculos de color de `28.dp`, ojo de ~30 dp, `✕` de ~34 dp).
- **Por qué**:
  ```kotlin
  // MoneyScreen.kt:158 — Row sin scroll horizontal
  Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      listOf("Movimientos", "Cuentas", "Categorías", "Gráficas").forEachIndexed { i, s -> Pill(s, tab == i) { tab = i } }
  }
  ```
- **Mitigación proporcionada**: Agregar `.horizontalScroll(rememberScrollState())` (y `maxLines = 1, softWrap = false`) a la fila de pestañas, usar `FlowRow` para los chips de Aire/UV, asegurar áreas táctiles ≥48 dp y agregar `semantics { contentDescription = ...; role = Role.Button }` en controles basados en símbolos/emojis.

#### 19. [MEDIA] Fuga de hilos en ubicación, caída total del clima por un dato nulo y estados/mensajes desactualizados en «Hoy» y «Ajustes»
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/brief/Brief.kt:310, 336, 346](../../phone/app/src/main/java/com/jjas/tools/phone/brief/Brief.kt#L310-L346), [TodayActivity.kt:153, 169](../../phone/app/src/main/java/com/jjas/tools/phone/brief/TodayActivity.kt#L153-L169) y [HomeScreen.kt:174-195, 290-335](../../phone/app/src/main/java/com/jjas/tools/phone/ui/HomeScreen.kt#L174-L195)
- **Qué pasa**:
  1. En `Brief.place` (línea 336), `Executors.newSingleThreadExecutor()` crea un hilo nuevo cada vez que la ubicación tiene >3 h y nunca llama a `shutdown()`, filtrando hilos con cada actualización. En la línea 346, `s[0].toDouble()` no usa `toDoubleOrNull()`.
  2. En `Brief.weather` (línea 310), `tc.getDouble(k)` lanza `JSONException` si Open-Meteo devuelve `null` en alguna hora, tirando todo el pronóstico (temperatura actual, máx/mín, lluvia, UV y AQI).
  3. En `TodayActivity`: cuando no hay internet (aunque ya tengas permiso de ubicación), muestra *«Sin clima: da permiso de ubicación aproximada en la app»* (línea 153); las horas del pronóstico se muestran como números sueltos (`1`, `13`, `22`) sin `:00` ni `h` (línea 169); y si faltan sueño y pasos se renderiza un `Row` vacío que deja un hueco extra.
  4. En `HomeScreen`: `MiCardCard` no reevalúa `nfc.isEnabled` al regresar de Ajustes (`ON_RESUME`), así que sigue mostrando el error rojo *«El NFC está apagado»* tras prenderlo; `BriefCard` tampoco refresca permisos en `ON_RESUME`, su botón «Mandar resumen» no se deshabilita mientras corre (tocar 2–3 veces manda resúmenes y audios duplicados), y «Abrir Hoy» abre `TodayActivity` aparte (sin barra inferior) pese a que «Hoy» ya es la pestaña 0.
- **Por qué**:
  ```kotlin
  // Brief.kt:336
  lm.getCurrentLocation(prov, cancel, java.util.concurrent.Executors.newSingleThreadExecutor()) { ... }
  ```
- **Mitigación proporcionada**: Reutilizar un executor compartido (o cerrarlo en `finally`), usar `optDouble(k).takeIf { !it.isNaN() }` en las horas, distinguir «sin permiso» de «sin conexión» en el clima, formatear las horas como `${h.hour}:00`, observar `ON_RESUME` en `MiCardCard`/`BriefCard` y añadir estado `busy` en «Mandar resumen».

#### 20. [BAJA] `VoiceNotes`: avisos consecutivos se cortan entre sí, posible pérdida de foco de audio y «Aún no hay» engañoso en el reloj
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt:152-160, 197-206, 212](../../phone/app/src/main/java/com/jjas/tools/phone/voice/VoiceNotes.kt#L152-L212) y [zepp/jjas-tools/page/voice.js:55](../../zepp/jjas-tools/page/voice.js#L55)
- **Qué pasa**:
  1. `VoiceNotes.say()` usa `QUEUE_FLUSH` y no revisa si ya se está hablando: si llegan dos avisos bancarios seguidos o uno mientras se lee el resumen largo de la mañana/noche, el segundo corta al primero a la mitad. Además, `say()` no marca `playing = true`, por lo que en el reloj no aparece «Detener» mientras habla el resumen.
  2. En `speak()`, si `t.speak(...)` devuelve `TextToSpeech.ERROR`, ni `onDone` ni `onError` se disparan, dejando el audio pausado (Spotify) y sin reproducir la nota. Si llega otra llamada mientras `tts` aún inicializa, se sobrescribe `tts` sin `shutdown()`.
  3. `json()` calcula `has` solo con `lastFile`, mientras `replay()` sí busca el archivo más reciente en la carpeta de WhatsApp (`newest(0)`). Si llegó una nota sin audífonos, el reloj muestra *«Aún no hay»* aunque tocar el botón sí la reproduciría.
- **Por qué**:
  ```kotlin
  // VoiceNotes.kt:200, 212
  t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nota") // sin revisar == TextToSpeech.ERROR
  .put("has", lastFile.isNotEmpty() && File(lastFile).exists())
  ```
- **Mitigación proporcionada**: Encolar (`QUEUE_ADD`) mensajes cortos de `say()` o gestionar una cola propia, verificar el código de retorno de `t.speak()` (llamando a `then()` si falla) y alinear el cálculo de `has` en `json()` con `replay()`.

#### 21. [BAJA] Reloj: `page/index.js` deja «Visto hace X min» desactualizado tras refrescar y `pilas.js` muestra `Cel +` viejo sin antigüedad
- **Archivo:línea**: [zepp/jjas-tools/page/index.js:36, 68-69](../../zepp/jjas-tools/page/index.js#L36-L69) y [zepp/jjas-tools/app-widget/pilas.js:49-53](../../zepp/jjas-tools/app-widget/pilas.js#L49-L53)
- **Qué pasa**:
  1. En `page/index.js`, si el último dato del teléfono tenía 5 min (mostrando *«Visto hace 5 min»*) y `fetchPhone()` obtiene el mismo porcentaje y estado de carga, la condición `Date.now() - old.ts > 600000` (10 min) es falsa y **no redibuja**, dejando *«Visto hace 5 min»* en pantalla aunque se acaba de actualizar (tampoco detecta cambios en `fullMin`). Además, con `fullMin === 60` muestra *«Lleno en ~1 h 0 min»* y tras >24 h muestra *«Visto hace 72 h»* en lugar de días.
  2. En el widget `pilas.js`, cuando el dato del cel tiene >30 min (incluso días), el aro se vuelve gris pero sigue mostrando el porcentaje viejo y `Cel +` (como si siguiera cargando) sin aclarar qué significa el gris ni que tocar actualiza abriendo la app.
- **Por qué**:
  ```js
  // page/index.js:36
  if (!this.dead && !this.sorting && (!old || old.lv !== v.lv || old.charging !== v.charging || Date.now() - old.ts > 600000)) this.draw()
  ```
- **Mitigación proporcionada**: En `page/index.js`, redibujar si `Date.now() - old.ts >= 120000` o si cambió `fullMin`, y reutilizar `fmtSince` / omitir `0 min`. En `pilas.js`, si el dato es viejo (>30 min), quitar el `+` de carga (o mostrar `--` si supera p. ej. 12 h).

#### 22. [BAJA] Bici en el reloj: «Se acaba hoy HH:MM» con 0 % y «Deshacer» borra varios viajes juntos si hubo >10
- **Archivo:línea**: [zepp/jjas-tools/utils/bike.js:32, 55-58, 80-87](../../zepp/jjas-tools/utils/bike.js#L32-L87)
- **Qué pasa**: Cuando `remaining === 0` (batería agotada), `etaTs` vale `now`, así que `page/bike.js:107` muestra *«0 km · 0 %»* junto a *«Se acaba hoy 14:32»* (la hora actual) en lugar de indicar que ya se acabó. Además, si haces más de `MAX_TRIPS = 10` viajes cortos en una carga (p. ej. mandados de 3 km con autonomía de 50 km), los más antiguos se fusionan en `trips[0]`; si deshaces hasta ahí, `bikeUndo` quita todos los km fusionados de golpe pero resta solo 1 a `totalTrips`. (Adicionalmente, en `utils/charge.js:24`, `st.unplug = st.top` registra la hora en que el reloj llegó a 100 %, no cuando se desconectó, por lo que cargarlo toda la noche infla la duración y dice «cargando» hasta que baja a 99 %.)
- **Por qué**:
  ```js
  // utils/bike.js:32
  etaTs: daily > 0 ? now + Math.round((remaining / daily) * DAY) : 0,
  ```
- **Mitigación proporcionada**: Devolver `etaTs: remaining > 0 && daily > 0 ? ... : 0` (mostrando *«Sin pila»* cuando `remaining <= 0`) y subir `MAX_TRIPS` (p. ej. a 30) o impedir deshacer un registro fusionado.

#### 23. [BAJA] Carátula: `lowBg` tapa la etiqueta en `cookie` con batería y falta validar `set > rise` en el arco solar
- **Archivo:línea**: [zepp/caratula/watchface/index.js:126-131, 170, 227](../../zepp/caratula/watchface/index.js#L126-L227)
- **Qué pasa**:
  1. Si editas el espacio `cookie` para mostrar la batería (`bat`), la etiqueta inferior `l_bat.png` se crea antes que `lowBg` (`low/bg.png`); al bajar de 15 %, el fondo rosa se dibuja encima y oculta la etiqueta.
  2. En `sunTimes` (línea 170), `(d.sunrise.hour || d.sunset.hour)` acepta un dato incompleto donde `sunset` sea `0:00` o `set <= rise`, lo que causaría división entre cero (`NaN`) en `updateSun` (`(m - sun.rise) / (sun.set - sun.rise)`).
- **Por qué**:
  ```js
  if (s.id === 'cookie') U.createWidget(U.widget.IMG, { ..., src: `${p}/l_${kind}.png` })
  if (bat) { const lowBg = U.createWidget(U.widget.IMG, { x, y, src: `${p}/low/bg.png` }) ... }
  ```
- **Mitigación proporcionada**: Mover `l_${kind}.png` dentro de `draw(dir)` (o sobre `lowBg`) y comprobar `set > rise + 60` en `sunTimes` antes de usar el dato del sensor.

#### 24. [BAJA] Textos desactualizados en el reloj («JJAS Tools» vs «Al Día») y pequeños fallos de redacción en el resumen hablado
- **Archivo:línea**: [phone/app/src/main/res/values/strings.xml:2](../../phone/app/src/main/res/values/strings.xml#L2), [zepp/jjas-tools/page/bike.js:18-19](../../zepp/jjas-tools/page/bike.js#L18-L19), [page/voice.js:41, 47](../../zepp/jjas-tools/page/voice.js#L41-L47), [page/card.js:27, 34, 56](../../zepp/jjas-tools/page/card.js#L27-L56) y [BriefText.kt:138, 141, 175-176](../../phone/app/src/main/java/com/jjas/tools/phone/brief/BriefText.kt#L138-L176)
- **Qué pasa**:
  1. La app del teléfono ya se llama **«Al Día»**, pero todas las pantallas de ayuda/error del reloj siguen diciendo *«Abre JJAS Tools en el teléfono»* (y `RidesCard` en `HomeScreen.kt:142` menciona solo Samsung Health).
  2. En `BriefText`, con lluvia dice *«18° y con lluvia ahora»* (`"y con"`), si el código WMO es desconocido dice solo *«Mañana.»*, y en voz dice *«hace 1 horas»* o *«7 horas 0 minutos»*.
- **Por qué**:
  ```kotlin
  // BriefText.kt:138, 176
  val now = listOfNotNull(d.nowTemp?.let { "$it°" }, sky(d.nowCode ?: d.code)).joinToString(" y ")
  .replace(Regex("""hace (\d+) h\b"""), "hace $1 horas")
  ```
- **Mitigación proporcionada**: Cambiar las referencias en el reloj a *«Abre Al Día en el teléfono»*, unir temperatura y cielo con coma cuando `sky` empieza con `"con "` y singularizar `1 hora` / omitir `0 minutos` en `spoken()`.

#### 25. [BAJA] Casos borde menores en `BalanceServer`, `MyFinanceImport` y `Brief` (sueño)
- **Archivo:línea**: [phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt:136](../../phone/app/src/main/java/com/jjas/tools/phone/metro/BalanceServer.kt#L136), [MyFinanceImport.kt:46-50, 82](../../phone/app/src/main/java/com/jjas/tools/phone/money/MyFinanceImport.kt#L46-L82) y [Brief.kt:190-192](../../phone/app/src/main/java/com/jjas/tools/phone/brief/Brief.kt#L190-L192)
- **Qué pasa**:
  1. `BalanceServer.phoneBattery()` no valida `lv in 0..100` (a diferencia de `Brief.kt:221`): ante un error del sistema podría enviar `Int.MIN_VALUE` al reloj.
  2. `MyFinanceImport.extractDb()` carga todo el `.mmbackup` con `readBytes()` y duplica el arreglo en RAM con `copyOfRange`; además al importar transferencias valida `r.from <= 0` pero no `r.to <= 0` (si `r.to == 0`, abonaría `$0` a la cuenta destino).
  3. En `Brief.gather()`, las sesiones de sueño se suman sin deduplicar traslapes entre fuentes de Health Connect (si Zepp y Samsung Health/Google Fit registran la misma noche, duplicaría las horas dormidas). Además, `BriefReceiver` en `AndroidManifest.xml:101-106` no escucha `TIMEZONE_CHANGED`/`TIME_SET`, por lo que al viajar de huso horario la alarma queda en la hora previa hasta el siguiente disparo.
- **Por qué**:
  ```kotlin
  // Brief.kt:191
  .mapValues { (_, v) -> v.sumOf { (it.endTime.toEpochMilli() - it.startTime.toEpochMilli()) / 60_000 } }
  ```
- **Mitigación proporcionada**: Validar `lv in 0..100` en `phoneBattery()`, copiar el `.zip` por streaming sin duplicar en RAM y validar `r.to <= 0`, fusionar intervalos de sueño traslapados (o filtrar una fuente) y añadir `TIMEZONE_CHANGED`/`TIME_SET` al `BriefReceiver`.

---

### Lo que está bien
- **Privacidad y diseño local**: Toda la base de dinero (`aldia.db`), avisos bancarios y reglas se quedan en el teléfono, el clima redondea coordenadas a ~10 km, `BalanceServer` solo escucha en `127.0.0.1` y `VoiceNotes` verifica audífonos y llamada activa antes de reproducir para evitar audios en altavoz.
- **Arquitectura de lógica pura**: Separar `BriefText`, `Logic`, `Model.balances`, `MyFinanceImport`, `utils/bike.js`, `utils/charge.js` y `watchface/sun.js` sin dependencias de Android/Zepp facilita las pruebas unitarias y mantiene el código limpio y legible.
- **Detalles bien resueltos de dinero y reloj**: Guardar todos los montos en centavos (`Long`) evita errores de punto flotante; la importación de MyFinance calcula el `opening` exacto para cuadrar saldos; el aprendizaje de reglas `banco → cuenta` y `comercio → categoría` agiliza la revisión nocturna; y la carátula + `utils/ui.js` cuidan bien la batería (actualización por minuto solo con pantalla encendida, `makeScreen` con limpieza de timers y gestos de mantener presionado para acciones destructivas).
