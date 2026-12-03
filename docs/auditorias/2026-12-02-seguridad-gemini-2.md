# Segunda auditoría de seguridad (Gemini + EGM), 2026-12-02

## Estado
- Resueltos: #1, #2, #3, #8, #9 de la [primera](2026-12-02-seguridad-gemini.md).
- **Nuevos Altos 1 y 2 (oráculo de fuerza bruta y relevo del reto en `/api/identidad`): resueltos quitando
  `/api/identidad` y `provesToken`.** Una PC conocida que aparece en otra IP ya no se mueve sola: el reloj pregunta
  «¿iMaps ahora en …?» y tú confirmas. Así el #4 queda cerrado: el token solo viaja a la dirección que tú aceptaste.

| ID | Hallazgo | Estado | Evidencia |
|---|---|---|---|
| **#1** (`S1`) | `/api/action` sin token ni CSRF | **Resuelto** | [server.js:908-928](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L908-L928) valida `hostPermitido` (403) y exige `Content-Type: application/json` en todo `POST` (415, sin CORS); [server.js:1002-1008](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L1002-L1008) exige `tokenValido`; [desk.js:8-29](https://github.com/JJAS-029/monitor_cel/blob/main/public/desk.js#L8-L29) y [DeskRepo.kt:364-367](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L364-L367) envían `X-Koala-Token` + JSON. |
| **#2** (`S5`) | Tareas en `auto` con `agy --mode accept-edits` | **Resuelto** | [voz.js:167-168](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L167-L168) fuerza `agente = 'claude'` para `modo === 'tarea'` (incluso con `seguir: true`); `correrGemini` solo corre en `pregunta` (`--mode plan`). *(Queda sin verificar si `agy --mode plan` bloquea toda escritura.)* |
| **#3** (`S10`) | Robo del token vía extras de `MainActivity` | **Resuelto** *(release)* | [MainActivity.kt:72-76](../../phone/wear/src/main/java/com/jjas/tools/wear/MainActivity.kt#L72-L76) restringe `"server"`/`"token"` a `FLAG_DEBUGGABLE`; [AndroidManifest.xml:28-35](../../phone/wear/src/main/AndroidManifest.xml#L28-L35) no activa `debuggable`. |
| **#4** (`S8/S10`) | Fuga de `X-Koala-Token` en `search()` y otras PCs | **Parcial** | La fuga directa quedó cerrada ([DeskRepo.kt:212-225](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L212-L225), [247](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L247), [491](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L491)), pero `provesToken()` es evasible por relevo de reto (ver **Nuevo #2**). |
| **#8** (`S10`) | `allowBackup="true"` sobre tokens | **Resuelto** | [AndroidManifest.xml:29](../../phone/wear/src/main/AndroidManifest.xml#L29) fija `android:allowBackup="false"`. |
| **#9** (`S6`) | Timeout en Windows deja procesos huérfanos | **Resuelto** | [voz.js:41-46](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L41-L46), [97-98](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L97-L98), [125-126](https://github.com/JJAS-029/monitor_cel/blob/main/src/voz.js#L125-L126) matan el árbol con `taskkill /T /F`. |

---

### Hallazgos NUEVOS de severidad Alta

1. **Oráculo de fuerza bruta offline del token en `GET /api/identidad` (`S2`/`S1`)**
   - **Dónde:** [server.js:1017-1023](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L1017-L1023), [permisos.js:19](https://github.com/JJAS-029/monitor_cel/blob/main/src/permisos.js#L19), [permisos.js:42-48](https://github.com/JJAS-029/monitor_cel/blob/main/src/permisos.js#L42-L48), [DeskRepo.kt:350-358](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L350-L358)
   - **Ataque:** Cualquier equipo en la LAN hace **una sola** petición sin autenticar `GET /api/identidad?n=<reto>` y obtiene `HMAC-SHA256(TOKEN, reto)`. Como `TOKEN` tiene solo 8 caracteres de 31 (`31⁸ ≈ 8.5×10¹¹ ≈ 39.6 bits`) y no usa KDF lenta, el atacante esquiva el bloqueo de 5 fallos ([permisos.js:57-67](https://github.com/JJAS-029/monitor_cel/blob/main/src/permisos.js#L57-L67)) y recupera el token **offline** con GPU en minutos, ganando acceso a `/api/permiso/responder`, `/api/voz` y `/api/action`.
   - **Propuesta:** Eliminar `/api/identidad` y no migrar automáticamente la `url` de una PC con token en `search()` (pedir confirmación manual en la UI del reloj). Si se requiere prueba automática, usar un secreto independiente de ≥ 128 bits (o derivar con `scrypt` costoso) **junto con** la corrección del hallazgo #2.

2. **Secuestro de PC y robo de `X-Koala-Token` por relevo del reto (*challenge relay*) (`S8`/`S10`)**
   - **Dónde:** [server.js:1017-1023](https://github.com/JJAS-029/monitor_cel/blob/main/src/server.js#L1017-L1023), [DeskRepo.kt:139-143](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L139-L143), [255-258](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L255-L258), [350-358](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L350-L358), [488-505](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L488-L505), [DeskScreens.kt:375-378](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L375-L378)
   - **Ataque:** Sin MitM ni fuerza bruta, un atacante en la LAN lee `sistema.host` de la PC real en `/api/state` (sin token) y abre el puerto `4747` suplantando ese `host`. Al correr `search()`, el reloj le envía `GET /api/identidad?n=<n>`; como el HMAC solo firma `n` (sin ligar la IP del servidor), el atacante reenvía el mismo `GET` a la PC real y devuelve el `h` auténtico. `provesToken()` da `true`, `found()` sobrescribe `url` manteniendo el `token` ([DeskRepo.kt:142](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L142)), y el `fetch()` inmediato siguiente entrega `X-Koala-Token` en claro al atacante.
   - **Propuesta:** Quitar el cambio automático de `url` en `search()` para PCs con token (pedir confirmación al usuario); o, si se mantiene `/api/identidad` (con clave fuerte por el #1), ligar la IP del servidor en el HMAC (`HMAC(clave, reto + "|" + ipServidor)`) y validarla en el reloj contra la IP consultada.

---

### Veredicto
**Aún no apto para una LAN no confiable**: los hallazgos #1, #2, #3, #8 y #9 quedaron resueltos, pero `/api/identidad` + `provesToken()` dejó parcial el #4 e introdujo dos fallos Altos (crackeo offline del token y relevo del reto) que siguen permitiendo a cualquiera en la misma Wi-Fi obtener `X-Koala-Token` y controlar la PC.
