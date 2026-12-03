# Auditoría de seguridad (Gemini + EGM), 2026-12-02: control remoto de agentes

## Estado (tanda de seguridad, 2026-12-02)
- **#1 (S1):** `/api/action` exige el token; todo POST debe ser `application/json` (CSRF) y las rutas `/api` y
  `/events` solo responden a un `Host` propio (DNS rebinding). El panel del celular pide el token una vez.
- **#2 (S5):** las tareas van siempre con Claude (hook de permisos); Gemini solo responde preguntas.
- **#3 (S10):** `server`/`token` por extras solo en versiones de pruebas (`FLAG_DEBUGGABLE`).
- **#4 (S8/S10):** el token solo va a su PC; buscar no manda token; una PC conocida que aparece en otra IP debe
  probar que conoce el token con `GET /api/identidad?n=reto` → HMAC-SHA256 (el token no viaja).
- **#8:** `allowBackup="false"`. **#9:** al vencer, `taskkill /T /F` del árbol de procesos.
- Probado (servidor de prueba): acción sin token 403, con token 200, POST no-JSON 415, Host ajeno 403, HMAC correcto.
- Pendiente (medio/bajo): datos visibles en la red local sin token (#5), HTTP en claro (#7), topes de entrada (#10).

Auditoría ejecutada mediante agente Goldfish (`auditor_seguridad`) contra [seguridad-agentes.md](../../docs/standards/seguridad-agentes.md) sobre `cel_minitor` y `tools/phone/wear` (solo lectura, sin ediciones).

> **Nota sobre cobertura:** En el directorio `tools/phone/wear/src/main/java/com/jjas/tools/wear/desk` se leyeron los 5 archivos referenciados desde `AndroidManifest.xml`, `MainActivity.kt` y `build.gradle.kts` (`AnswerReceiver.kt`, `DeskCalc.kt`, `DeskRepo.kt`, `DeskScreens.kt`, `DeskService.kt`). Cualquier archivo adicional no referenciado en ese directorio queda marcado como **sin verificar** al no disponer de herramienta de listado de directorios sin usar comandos de shell.

---

## Hallazgos (ordenados de mayor a menor severidad)

### 1. `/api/action` sin token ni protección CSRF
- **ID:** `S1` · **Severidad:** **Alta**
- **Dónde:** [server.js:805-881](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L805-L881), [server.js:894-903](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L894-L903), [server.js:981-987](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L981-L987), [controles.js:12-27](https://github.com/JJAS-029/monitor_cel/blob/main/src/controles.js#L12-L27), [controles.js:61-71](https://github.com/JJAS-029/monitor_cel/blob/main/src/controles.js#L61-L71), [sistema.js:161-182](https://github.com/JJAS-029/monitor_cel/blob/main/src/sistema.js#L161-L182)
- **Ataque:** `POST /api/action` no exige `X-Koala-Token`, no valida `esLocal` ni verifica `Origin`, `Host` o `Content-Type`:
  1. *Atacante en la misma Wi-Fi/LAN:* envía peticiones `POST` a `http://<ip-pc>:4747/api/action` sin autenticación y ejecuta acciones en la PC: bloquear Windows (`tipo: "bloquear"` → `rundll32.exe user32.dll,LockWorkStation`), lanzar `powershell.exe` para volumen/multimedia (`tipo: "media"`), disparar `agy.exe` (`tipo: "consultarAntigravity"`), activar/forzar consultas a `api.anthropic.com` con el OAuth del usuario (`tipo: "activarApi"` / `"consultarApi"`), registrar URLs arbitrarias en `config.json` (`tipo: "agregarServicio"`) para hacer SSRF persistente cada 60 s contra puertos internos/LAN leyendo el resultado en `/api/state`, y manipular alarmas, pomodoro y `compartido.json`.
  2. *Página web maliciosa abierta en la propia PC:* como `leerCuerpo()` ([server.js:894-903](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L894-L903)) parsea JSON sin exigir `Content-Type: application/json`, un sitio externo puede disparar un `POST` cross-origin «simple» (sin preflight CORS, p. ej. con `text/plain`) hacia `http://127.0.0.1:4747/api/action` y lograr los mismos efectos.
- **Propuesta:** Exigir `permisos.tokenValido(req)` en `POST /api/action` (el reloj ya manda el token en [DeskRepo.kt:212](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L212)). En el panel web ([desk.js:7-13](https://github.com/JJAS-029/monitor_cel/blob/main/public/desk.js#L7-L13), [index.html:214-218](https://github.com/JJAS-029/monitor_cel/blob/main/public/index.html#L214-L218)), pedir el token una vez (en `localStorage`) y enviarlo en `X-Koala-Token`; además rechazar `POST` sin `Content-Type: application/json` o con `Origin` ajeno al servidor.

---

### 2. Tareas en modo `auto` pueden saltar permisos vía `agy --mode accept-edits`
- **ID:** `S5` · **Severidad:** **Alta**
- **Dónde:** [voz.js:40-47](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L40-L47), [voz.js:106-114](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L106-L114), [voz.js:157-162](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L157-L162); contraste con [DeskRepo.kt:78](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L78) y [DeskScreens.kt:334-336](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L334-L336)
- **Ataque:** El agente por defecto en el reloj es `"auto"` y la UI promete `"En <repo> · los permisos te llegan aquí"`. Sin embargo, si a Claude le queda ≤ 25 % de cuota (o su cuota es `null`), `elegirAgente()` redirige silenciosamente la tarea a `correrGemini()`, que invoca `agy` con `--mode accept-edits` ([voz.js:111](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L111)). Ese modo aplica ediciones de archivos sin pasar por `koala-permiso.py` ni pedir confirmación en el reloj: ante una *prompt injection* en archivos del repo, un dictado mal transcrito o un token comprometido, el agente modifica archivos sensibles (scripts, `package.json`, hooks) sin aprobación del usuario. *(Si `agy --mode plan` bloquea estrictamente toda escritura/comando en `pregunta` queda **sin verificar**.)*
- **Propuesta:** No ejecutar `modo === 'tarea'` con `agy --mode accept-edits`: enrutar siempre `tarea` únicamente a Claude (donde actúa `PermissionRequest`), o restringir Gemini a `pregunta` hasta que exista aprobación por herramienta en el reloj.

---

### 3. Robo del token desde otra app del reloj vía extras de `MainActivity`
- **ID:** `S10` (impacta `S1`/`S2`) · **Severidad:** **Alta**
- **Dónde:** [AndroidManifest.xml:193-202](../../phone/wear/src/main/AndroidManifest.xml#L193-L202), [MainActivity.kt:68-73](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L68-L73), [DeskRepo.kt:117-131](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L117-L131), [DeskRepo.kt:208-216](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L208-L216)
- **Ataque:** `MainActivity` está exportada (`android:exported="true"`) y en `handle(intent)` acepta los extras `"server"` y `"token"` de cualquier `Intent`. Otra app instalada en el reloj —sin permisos especiales— puede abrir `MainActivity` pasando únicamente `"server"` apuntando a un servidor controlado por el atacante (en la LAN o en Internet, ya que `normalize()` acepta cualquier host). `DeskRepo.saveServer()` cambia la URL de la PC activa conservando intacto el `token` real; en el siguiente sondeo o SSE, `DeskRepo.open()` envía `X-Koala-Token` con el token legítimo al servidor del atacante, permitiéndole aprobar permisos de Claude y lanzar tareas en la PC.
- **Propuesta:** Quitar la lectura de extras `"server"` y `"token"` en `MainActivity.handle()` en builds de release (o limitarla a debug y borrar el token si se cambia `server`), dejando la configuración solo en la UI del reloj ([DeskScreens.kt:379-391](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L379-L391)).

---

### 4. El reloj filtra `X-Koala-Token` al escanear la LAN (`/24`) y al probar otras PCs
- **ID:** `S8` / `S10` · **Severidad:** **Alta**
- **Dónde:** [DeskRepo.kt:139-143](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L139-L143), [DeskRepo.kt:208-223](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L208-L223), [DeskRepo.kt:238-252](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L238-L252), [DeskRepo.kt:444-483](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L444-L483), [DeskCalc.kt:102-106](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskCalc.kt#L102-L106)
- **Ataque:** Cualquier dispositivo en la misma Wi-Fi —sin MitM ni ARP spoofing— solo necesita escuchar en el puerto `4747`. Cuando el reloj corre `search()` (manual o automáticamente en `fetch()` si la PC real no responde, [DeskRepo.kt:249-252](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L249-L252)), barre la subred `/24` y llama a `get(net, "http://$ip:4747/api/state")`. Como `get()` usa `open()`, envía automáticamente `X-Koala-Token` de la PC real a cualquier equipo con el puerto `4747` abierto. Además, si ese servidor falso devuelve un JSON con `"necesidades"` y el mismo `sistema.host`, `found()`/`placeFound()` reemplazan la `url` de la PC víctima manteniendo su `token`. Un bug similar en [DeskRepo.kt:239-247](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L239-L247) envía el `token` de la PC activa al probar otras PCs guardadas en lugar de `p.token`. Con el token robado, el atacante aprueba permisos y ejecuta tareas en la PC real.
- **Propuesta:** Añadir `authToken: String? = token` a `open()` y `get()`, pasando `authToken = null` en `search()` ([DeskRepo.kt:473](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L473)) y `authToken = p.token` al probar otras PCs ([DeskRepo.kt:241](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L241)). No sobrescribir automáticamente la `url` de una PC con token solo por coincidencia de `sistema.host` sin confirmación del usuario.

---

### 5. Exposición de datos sensibles en rutas sin token (`/api/state`, `/events`, `/events/reloj`, `/api/antigravity/raw`)
- **ID:** `S7` · **Severidad:** **Media**
- **Dónde:** [server.js:566-567](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L566-L567), [server.js:706-785](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L706-L785), [server.js:909-944](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L909-L944), [server.js:1065](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L1065), [notificaciones.js:75-115](https://github.com/JJAS-029/monitor_cel/blob/main/src/notificaciones.js#L75-L115), [permisos.js:83-89](https://github.com/JJAS-029/monitor_cel/blob/main/src/permisos.js#L83-L89), [voz.js:179-181](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L179-L181), [antigravity.js:158](https://github.com/JJAS-029/monitor_cel/blob/main/src/antigravity.js#L158)
- **Ataque:** El servidor escucha en `0.0.0.0:4747` y responde estas rutas sin token (en `/events/reloj`, [server.js:911](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L911) solo marca `res.relojConToken` pero entrega el stream igual). Cualquiera en la red local puede leer en tiempo real:
  - **`/api/state` y `/events`:** las últimas 15 notificaciones toast de Windows (y cada una en vivo por SSE) de WhatsApp, Telegram, Discord, Teams, correo y navegadores —incluyendo códigos OTP/2FA y mensajes privados—; el permiso pendiente (`permiso.resumen` con hasta 300 chars del comando Bash/ruta/URL); el último trabajo de voz (`texto` hasta 2000 chars, `respuesta` hasta 1200 chars, `sesion`, `repo`), avisos de terminal y lista de repositorios Git (`voz.repos`); mensajes de commits por SSE; títulos de multimedia; URLs de servicios monitoreados; alarmas; ciudad; proyectos activos y mapa horario semanal (`hoy.mapa`); hostname y métricas.
  - **`/events/reloj`:** `permiso` completo, `voz` completo, `claudeNecesita`, `sistema.host`, actividad y cuotas.
  - **`/api/antigravity/raw`:** hasta 4000 chars de salida cruda de `agy`.
  *(Confirmado que ni `reloj-token` ni el OAuth de `.credentials.json` salen en estas rutas.)*
- **Propuesta:** Exigir `permisos.tokenValido(req)` en `/events/reloj`, `/api/antigravity/raw` (o solo `esLocal`), `/events` y `/api/state`; o si `/api/state` debe permanecer abierto para descubrimiento/estado mínimo, omitir los campos sensibles (`notificaciones`, `permiso`, `voz`, `claudeNecesita`, `servicios`, `alarmas`, `media`, `hoy.proyectos`) cuando no haya token válido.

---

### 6. Rutas `esLocal` vulnerables a CSRF cross-origin y DNS rebinding desde el navegador
- **ID:** `S3` · **Severidad:** **Media**
- **Dónde:** [server.js:894-907](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L894-L907), [server.js:953-979](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L953-L979), [permisos.js:25-28](https://github.com/JJAS-029/monitor_cel/blob/main/src/permisos.js#L25-L28), [permisos.js:79-104](https://github.com/JJAS-029/monitor_cel/blob/main/src/permisos.js#L79-L104), [koala-permiso.py:24-29](https://github.com/JJAS-029/monitor_cel/blob/main/scripts/koala-permiso.py#L24-L29), [avisa.py:22-29](https://github.com/JJAS-029/monitor_cel/blob/main/scripts/avisa.py#L22-L29)
- **Ataque:** Aunque `esLocal(req)` valida `req.socket.remoteAddress`, el navegador del usuario en la propia PC también conecta desde `127.0.0.1`/`::1`:
  1. *CSRF:* una web maliciosa abierta en la PC puede enviar un `POST` «simple» (`Content-Type: text/plain`) a `/api/permiso`, `/api/permiso/cancelar` o `/api/aviso`, inyectando solicitudes falsas al reloj, sobrescribiendo/cancelando el único permiso `pendiente` real ([permisos.js:32](https://github.com/JJAS-029/monitor_cel/blob/main/src/permisos.js#L32)) o disparando avisos falsos.
  2. *DNS rebinding:* `server.js:906` no valida la cabecera `Host`. Un dominio del atacante reasociado a `127.0.0.1` obtiene acceso same-origin a `/api/state`, `/events` y `GET /api/permiso/<id>` (pudiendo consumir y borrar la decisión en [permisos.js:96](https://github.com/JJAS-029/monitor_cel/blob/main/src/permisos.js#L96) antes que `koala-permiso.py`).
- **Propuesta:** Validar `Host` contra una lista blanca (`localhost:4747`, `127.0.0.1:4747`, `[::1]:4747`, `<hostname>.local:4747` e IPs locales) devolviendo `403`; en rutas `esLocal` y `POST`, rechazar peticiones con `Origin` externo o `Sec-Fetch-Site: cross-site` y exigir `Content-Type: application/json`; opcionalmente autenticar también `koala-permiso.py` y `avisa.py` leyendo `~/.claude/koala/reloj-token`.

---

### 7. Tráfico HTTP en claro sin protección contra escucha, replay ni alteración del permiso mostrado
- **ID:** `S8` · **Severidad:** **Media**
- **Dónde:** [server.js:5](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L5), [server.js:905](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L905), [server.js:1065](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L1065), [AndroidManifest.xml:35](../../phone/wear/src/main/AndroidManifest.xml#L35), [DeskRepo.kt:208-216](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L208-L216), [DeskRepo.kt:360-414](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L360-L414)
- **Ataque:** Todo viaja por HTTP plano (`usesCleartextTraffic="true"` global en el reloj) sin firma ni nonce. Un atacante en la misma Wi-Fi con MitM (ARP spoofing, router comprometido o AP gemelo) puede: (1) capturar `X-Koala-Token` en claro y reusarlo en `/api/voz` o `/api/permiso/responder`; (2) repetir peticiones `POST /api/voz` capturadas en otro momento; (3) alterar en tránsito `permiso.resumen` para mostrar un comando inofensivo en el reloj manteniendo el mismo `permiso.id`, engañando al usuario para aprobar un comando peligroso.
- **Propuesta:** Documentar el riesgo y restringir el puerto `4747` al perfil Privado en el Firewall de Windows. Para mitigarlo en protocolo: usar HTTPS con certificado local autofirmado anclado (*pinning*) en el reloj, o como alternativa liviana reemplazar el envío del token en claro por una firma `HMAC-SHA256(token, método + ruta + timestamp + nonce + cuerpo)` con ventana de 30 s y caché de nonces; acotar `usesCleartextTraffic` con un `network_security_config.xml`.

---

### 8. Respaldo en la nube habilitado sobre las preferencias con tokens del reloj
- **ID:** `S10` (impacta `S2`) · **Severidad:** **Media**
- **Dónde:** [AndroidManifest.xml:29](../../phone/wear/src/main/AndroidManifest.xml#L29), [DeskRepo.kt:68](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L68), [DeskRepo.kt:107](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L107), [DeskCalc.kt:86-88](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskCalc.kt#L86-L88)
- **Ataque:** Los tokens se almacenan en claro en `SharedPreferences("desk", MODE_PRIVATE)`, pero el manifiesto declara `android:allowBackup="true"` sin `dataExtractionRules` ni `fullBackupContent`. Android Auto Backup puede subir `desk.xml` (con todos los tokens y el caché `last` del estado de la PC) a Google Drive o transferirlo a otro dispositivo, sacándolo del almacenamiento privado local.
- **Propuesta:** Cambiar a `android:allowBackup="false"` en [AndroidManifest.xml:29](../../phone/wear/src/main/AndroidManifest.xml#L29) o excluir el archivo de preferencias de tokens mediante `dataExtractionRules`/`fullBackupContent`.

---

### 9. Timeout en Windows puede dejar procesos huérfanos y romper el candado de un solo trabajo
- **ID:** `S6` · **Severidad:** **Baja**
- **Dónde:** [voz.js:84](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L84), [voz.js:89-90](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L89-L90), [voz.js:114](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L114), [voz.js:117-118](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L117-L118), [voz.js:151](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L151)
- **Ataque:** En Windows, `correrClaude()` usa `shell: true` (crea `cmd.exe` → `claude`). Al expirar `LIMITE_MS`, `hijo.kill()` termina solo `cmd.exe` y marca `trabajo.estado = 'error'` de inmediato, dejando a `claude` (o subprocesos de `agy.exe`) corriendo más allá del límite mientras el candado de [voz.js:151](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L151) ya permite lanzar otro trabajo concurrente sobre el mismo repo.
- **Propuesta:** Al vencer el timeout en Windows, matar el árbol completo con `execFile('taskkill', ['/PID', String(hijo.pid), '/T', '/F'])` (o resolver `claude` sin `shell: true`) y liberar el estado ocupado al confirmar el cierre.

---

### 10. Entradas, colecciones y lectura de cuerpo sin topes estrictos
- **ID:** `S9` · **Severidad:** **Baja**
- **Dónde:** [server.js:124](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L124), [server.js:765](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L765), [server.js:832-835](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L832-L835), [server.js:860-874](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L860-L874), [server.js:894-903](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L894-L903), [server.js:964](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L964), [alarmas.js:81-95](https://github.com/JJAS-029/monitor_cel/blob/main/src/koala-core/alarmas.js#L81-L95), [permisos.js:33-34](https://github.com/JJAS-029/monitor_cel/blob/main/src/permisos.js#L33-L34)
- **Ataque:** `leerCuerpo()` deja de concatenar al superar `64000` caracteres, pero un primer chunk grande supera el límite y un cliente lento/infinito nunca recibe `413` (además en `/api/permiso/responder` se lee el cuerpo antes de validar el token). Faltan límites de longitud/cantidad en `crearAlarma`, `setCiudad`, `agregarServicio` (sin restringir esquema `http:`/`https:`), `notifsDescartadas`, conexiones SSE simultáneas (`clientesSSE`/`clientesReloj`) y purga por TTL de `fallos`/`decisiones`.
- **Propuesta:** Medir bytes en `leerCuerpo()` y abortar con `413` > 64 KB; validar el token antes de leer el cuerpo en `/api/permiso/responder`; poner topes a alarmas, ciudad, servicios (solo `http:`/`https:`), descartes, SSE simultáneos y purga por TTL en `fallos`/`decisiones`.

---

### 11. Endurecimiento menor en bloqueo por fallos y generación del token
- **ID:** `S2` · **Severidad:** **Baja**
- **Dónde:** [permisos.js:19](https://github.com/JJAS-029/monitor_cel/blob/main/src/permisos.js#L19), [permisos.js:34](https://github.com/JJAS-029/monitor_cel/blob/main/src/permisos.js#L34), [permisos.js:42-45](https://github.com/JJAS-029/monitor_cel/blob/main/src/permisos.js#L42-L45), [permisos.js:57-67](https://github.com/JJAS-029/monitor_cel/blob/main/src/permisos.js#L57-L67)
- **Ataque:** El bloqueo tras 5 fallos (`fallos`) es solo por IP y en memoria (rotar IP local o reiniciar el proceso resetea el contador, aunque con 31⁸ ≈ 8.5×10¹¹ combinaciones la fuerza bruta en línea sigue siendo inviable). `LETRAS[b % LETRAS.length]` tiene un leve sesgo de módulo (`256 % 31 = 8`), y `{ mode: 0o600 }` en NTFS de Windows es ignorado.
- **Propuesta:** Usar `crypto.randomInt(LETRAS.length)` para distribución uniforme y añadir un límite global de intentos fallidos por ventana de tiempo además del conteo por IP.

---

## Puntos «sin verificar»
1. **Posibles archivos no referenciados en `tools/phone/wear/src/main/java/com/jjas/tools/wear/desk`:** *sin verificar* (se auditaron los 5 archivos referenciados).
2. **Restricción real de `agy --mode plan` ([voz.js:111](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L111)):** *sin verificar* si el binario `agy.exe` impide toda escritura/ejecución en modo `plan`.
3. **Configuración local fuera del repo (`~/.claude/settings.json`, ACL NTFS de `~/.claude/koala/reloj-token`, Firewall de Windows e historial Git):** *sin verificar*.

---

## Bien hecho
1. **Token sólido y aislado en el servidor (`S2`):** [permisos.js:19-54](https://github.com/JJAS-029/monitor_cel/blob/main/src/permisos.js#L19-L54) genera 8 caracteres aleatorios de un alfabeto de 31, compara con `crypto.timingSafeEqual`, guarda el token en `~/.claude/koala/reloj-token` fuera de `CLAVES_COMPARTIDAS` ([server.js:61-64](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L61-L64)) y nunca lo registra en logs ni en `/api/state`.
2. **Dictado aislado de la shell y repos en lista blanca (`S4`):** [voz.js:84](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L84), [voz.js:103](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L103) y [voz.js:114](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L114) pasan el texto dictado por `stdin` a `claude` y como argumento sin shell a `agy.exe`, validan `sesion` por regex y restringen `repo` contra `descubrirReposGit()`.
3. **Preguntas a Claude de solo lectura e IP local real (`S3`/`S5`):** [voz.js:81](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L81) limita `pregunta` a `--tools Read,Grep,Glob`; [permisos.js:25-28](https://github.com/JJAS-029/monitor_cel/blob/main/src/permisos.js#L25-L28) usa `req.socket.remoteAddress` (sin confiar en cabeceras) y `/api/voz` + `/api/permiso/responder` exigen token.
4. **Componentes del reloj encapsulados y sin fugas en UI/logs (`S10`):** [AndroidManifest.xml:76-88](../../phone/wear/src/main/AndroidManifest.xml#L76-L88) mantiene `AnswerReceiver` y `DeskService` con `android:exported="false"`, [DeskService.kt:234](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L234) usa `FLAG_IMMUTABLE`, y ni la UI ([DeskScreens.kt:385-386](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L385-L386)) ni los logs exponen el token.
5. **Hook de permisos con cierre seguro (`S5`/`S9`):** [koala-permiso.py:60-83](https://github.com/JJAS-029/monitor_cel/blob/main/scripts/koala-permiso.py#L60-L83) cancela tras 30 s en `finally` y ante cualquier error devuelve la decisión a la PC sin autoaprobar.

---

## Veredicto
**No apto para usarse fuera de una red estrictamente controlada hasta cerrar los 4 hallazgos de severidad Alta**: hoy cualquiera en la LAN o una web en la PC puede ejecutar acciones vía `/api/action` sin token, el reloj regala el token al primer puerto 4747 en `search()` y permite secuestrar su servidor desde otra app vía `MainActivity`, y las tareas en modo `auto` pueden saltarse la aprobación de permisos con `agy --mode accept-edits`.
