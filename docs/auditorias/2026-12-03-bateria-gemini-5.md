# Quinta auditoría de batería — Gym y Bici Kit

**Hallazgos de severidad Alta:** 0.

## Hallazgos

### 1. Ráfaga de Wi-Fi sin corte, fuera de `WhileVisible` y activa durante la sesión
- **ID:** `R2`, `R4`, `D4` (discrepancia con [gym-boceto.md](../../docs/designs/gym-boceto.md#L39-L76))
- **Severidad:** Media
- **Dónde:** [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L69-L76), [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L106), [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L274), [GymRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymRepo.kt#L87-L104), [GymRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymRepo.kt#L138-L147), [MainActivity.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L123-L128)
- **Qué pasa:** `GymScreen` usa `LaunchedEffect(Unit)` (no `WhileVisible`) para `GymRepo.load()` y luego `toCopy.indices.filter { !GymRepo.toCopy[it].second }.forEach { GymRepo.send(it) }`. El bucle corre aunque `load()` ya falló y aunque `session != null` (contradiciendo «sin red durante la sesión»); además `gym` sigue en el back stack al entrar a `gymset`. Cada `send(i)` toma y suelta `holdWifi()` por separado sin abortar al primer fallo ni verificar `DeskRepo.server.isEmpty()`. `GymSummaryScreen` dispara otro `send(idx)` en `LaunchedEffect` justo al terminar (en el gym) y «Actualizar rutina» no bloquea doble toque ni usa `WhileVisible`.
- **Costo estimado:** Sin Wi-Fi de casa con *N* sesiones pendientes, enciende/escanea Wi-Fi `N + 1` veces (`8 s` de `waitWifi()` c/u: 32 s con 3 sesiones, hasta ~168 s con 20), más 8 s al terminar sesión; en casa hace `N + 1` ciclos de `requestNetwork`/`unregisterNetworkCallback`.
- **Propuesta:** Unificar en `GymRepo.syncOnOpen()` dentro de `WhileVisible`: salir si `session != null` o `DeskRepo.server.isEmpty()`, tomar `holdWifi()` una sola vez para `load()` (solo si `week` vacía o caché >10 min) y `send()` pendientes abortando al primer fallo (`if (!ok) break`). Mover el `send` de `GymSummaryScreen` a `WhileVisible` y deshabilitar «Actualizar rutina» mientras descarga.
- **Cómo verificarlo:** Sin Wi-Fi de casa y con 3 sesiones pendientes, abrir Gym y entrar a «Empezar» o apagar pantalla; en `adb logcat -s Desk` y `adb shell dumpsys connectivity` debe verse ≤1 `requestNetwork` (0 con sesión activa) liberado al salir de `GymScreen`.

### 2. `keepScreenOn` durante todo el descanso sin tope ni reloj monotónico
- **ID:** `D3` (contraste con [gym-boceto.md](../../docs/designs/gym-boceto.md#L40-L41))
- **Severidad:** Media
- **Dónde:** [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L165-L186), [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L239), [GymCalc.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymCalc.kt#L54)
- **Qué pasa:** `GymSetScreen` fija `view.keepScreenOn = resting` todo el descanso para que `WhileVisible` pueda vibrar al vencer. `ex.rest` no tiene tope máximo y `restUntil` usa `System.currentTimeMillis()`, vulnerable a un salto de reloj o un JSON anómalo.
- **Costo estimado:** En 18–24 series × 90 s de descanso, mantiene el panel AMOLED activo y CPU a 1 Hz durante 27–36 min por sesión; sin límite ante `descanso` erróneo o ajuste de reloj.
- **Propuesta:** Como mínimo inmediato, acotar `ex.rest.coerceIn(5, 300)` y medir la vigencia de `keepScreenOn` con `SystemClock.elapsedRealtime()`. Para mayor ahorro (como indica el boceto), quitar `keepScreenOn` y usar una alarma única cancelable por descanso para vibrar con pantalla apagada.
- **Cómo verificarlo:** Comparar `adb shell dumpsys batterystats --charged com.jjas.tools.wear` (`Screen on`) en una sesión de 45 min con/sin `keepScreenOn` y probar `descanso: 99999` verificando acotación ≤300 s.

### 3. Cuenta regresiva a 1 Hz recompone toda `GymSetScreen` y `ToolList`
- **ID:** `U2`
- **Severidad:** Media
- **Dónde:** [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L165-L179), [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L188-L262)
- **Qué pasa:** `var now` se actualiza cada 1 s en `WhileVisible` y se lee en el cuerpo de `GymSetScreen` (`resting = GymRepo.restUntil > now`) y en `ToolList`, recomponiendo toda la pantalla —steppers, botones y `exerciseList(spec, s)`— cada segundo.
- **Costo estimado:** ~1,500–2,000 recomposiciones completas de toda la lista por entrenamiento durante descansos.
- **Propuesta:** Usar `val resting = GymRepo.restUntil > 0L` en `GymSetScreen` y aislar `now` + `WhileVisible` dentro de un composable `RestBanner` en un único `item { ... }`.
- **Cómo verificarlo:** Con Layout Inspector (Recomposition Counts) durante 30 s de descanso: `GymSetScreen` y `exerciseList` deben marcar 0 recomposiciones mientras corre el contador.

### 4. Escrituras redundantes y sin agrupar en `SharedPreferences` en `GymRepo`
- **ID:** `A1`, `A2`
- **Severidad:** Media
- **Dónde:** [GymRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymRepo.kt#L100-L101), [GymRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymRepo.kt#L116-L135), [GymRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymRepo.kt#L144), [GymRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymRepo.kt#L154-L157), [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L238-L239), [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L247), [GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L314-L315)
- **Qué pasa:** `load()` reserializa y guarda `week` y `routine` en dos `.apply()` en cada apertura aunque no haya cambios; cada `send()` reserializa hasta 20 sesiones en `saveList()`; `finish()` hace 3 `.apply()`, `discard()` y registrar serie hacen 2, y `rest(0)` escribe aunque `restUntil` ya sea `0`.
- **Costo estimado:** Serializaciones JSON y escrituras flash innecesarias al abrir Gym, cambiar de ejercicio y sincronizar sesiones.
- **Propuesta:** En `load()`, guardar solo si `w != week || newCycle != cycle` en un único `.apply()` (sin duplicar `"routine"`); añadir `if (restUntil == until) return` en `rest()`; agrupar en un solo `.apply()` `finish()`, `discard()`, `logAndRest()` y el lote de envíos.
- **Cómo verificarlo:** Con `StrictMode.ThreadPolicy` (`detectDiskWrites`) o log en `prefs.edit()`, abrir Gym dos veces en casa y tocar ejercicios sin descanso activo: 0 escrituras en `gym.xml`.

### 5. `getJson`/`postJson` no validan `hasLanPermission` y `getJson` usa timeout largo
- **ID:** `R2`, `R4`
- **Severidad:** Baja
- **Dónde:** [DeskRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L351-L374)
- **Qué pasa:** Ninguno valida `hasLanPermission(app)` antes de `waitWifi()` (8 s) y abrir socket; `getJson` fija `readTimeout = 15_000` ms, que sumado a `waitWifi()` (8 s) y `connectTimeout` (4 s) puede retener Wi-Fi hasta 27 s si el servidor se cuelga.
- **Costo estimado:** 8 s de Wi-Fi desperdiciados por llamada en Android 17+ sin permiso LAN; hasta 27 s con servidor colgado.
- **Propuesta:** Devolver `null`/`false` inmediato si `!hasLanPermission(app)` (también antes de `holdWifi()` en `GymRepo`) y usar `readTimeout` de 6–8 s para lectura normal (dejando 12–15 s solo con `fresh = true`).
- **Cómo verificarlo:** En Android 17+ sin permiso LAN (o test/log `Desk`), abrir Gym y confirmar que `waitWifi()` no se invoca y falla al instante.

*(Sin verificar: `KitRepo.warnIfDue` en [KitRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/KitRepo.kt#L56-L68) no llama `init(ctx)` internamente; sin impacto continuo de batería, pero conviene verificar que su llamador externo sí inicializa `KitRepo`.)*

---

## Bien hecho
1. **Bici Kit con costo prácticamente nulo** ([BikeKitScreen.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/BikeKitScreen.kt), [KitRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/KitRepo.kt), [KitCalc.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/KitCalc.kt)): cero red, cero sensores, cero alarmas y cero bucles; solo calcula al abrir y guarda ante toque explícito.
2. **Semana offline con ciclo repetible** ([GymRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymRepo.kt), [GymCalc.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymCalc.kt)): evita depender de red entre series o días sin PC.
3. **Bucle de descanso bajo `WhileVisible` y limpieza en `onDispose`** ([GymScreens.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/gym/GymScreens.kt#L167-L186)): detiene el ticker de 1 s al apagar pantalla (`U1`) y suelta `keepScreenOn` al salir.
4. **`getJson`/`postJson` cancelables y solo Wi-Fi** ([DeskRepo.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L351-L374)): evitan el proxy Bluetooth y cierran el socket al cancelarse vía `blockingIo`.
5. **Fondo negro AMOLED e inicialización perezosa** ([ToolList.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/ui/ToolList.kt), [MainActivity.kt](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt)): sin servicios ni alarmas en segundo plano; ambos repos se inicializan solo al abrir su pantalla.

---

## Veredicto
Bici Kit está impecable y no hay hallazgos de severidad Alta, pero conviene corregir en Gym la sincronización Wi-Fi sin corte ni `WhileVisible`, el `keepScreenOn` sin tope y la recomposición completa a 1 Hz durante el descanso antes de darlo por cerrado en batería.
