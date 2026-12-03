# Cuarta auditoría de batería (Gemini + EGM), 2026-12-02

**Veredicto: la app está lista en batería.** Quedan ajustes medios no bloqueantes (M1, M2, M4).

| ID | Estado | Evidencia en código |
|---|---|---|
| **A1** | **resuelto** | [DeskService.kt:89-93](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L89-L93) y [L102-110](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L102-L110) revisan `MAX_RUN_MS` al inicio de cada vuelta y dentro de `stream()`; en latidos (`d == null`) actualiza `lastBusy` si alguien sigue trabajando. |
| **A2** | **resuelto** | [DeskRepo.kt:330-339](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L330-L339) (`blockingIo`) usa vigilante `UNDISPATCHED` y cierre idempotente con `AtomicBoolean`; `stream()` ([L287-319](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L287-L319)) llama `ensureActive()` y relanza `CancellationException`. |
| **A3** | **resuelto** | `answer()` ([DeskRepo.kt:362-379](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L362-L379)) y `send()` ([L393-413](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L393-L413)) abortan con `OFFLINE` si `waitWifi() == null` y usan `blockingIo(c)`, cortando el socket dentro de los 7 s de [AnswerReceiver.kt:26-33](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/AnswerReceiver.kt#L26-L33). |
| **M1** | **parcial** | Resueltos `WhileVisible(lanOk, DeskRepo.server)` ([DeskScreens.kt:127](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L127)), mutaciones en `Dispatchers.Main` ([L149-153](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L149-L153)) y evitar 2.º SSE con `liveOpen > 0` ([L146](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L146)). Pendiente: ignora latidos (`if (e != null)` en [L149](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L149)) y `fresh` ([L219](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskScreens.kt#L219)) puede caducar a los 30 s; además `L146` (`continue`) sigue llamando `fetch()` cada 15 s con pantalla visible pese al SSE activo. |
| **M2** | **sin resolver** | Sin cambios en [DeskRepo.kt:161-190](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L161-L190): `onAvailable`/`onLost` ([L167-168](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L167-L168)) siguen sin sincronizar ni validar `wifiCb === this`, y `.onFailure` ([L178](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskRepo.kt#L178)) mantiene el doble decremento de `holders`. |
| **M3** | **resuelto** | [DeskService.kt:34, 47-50](../../phone/wear/src/main/java/com/jjas/tools/wear/desk/DeskService.kt#L34-L50) usa `loopJob?.isActive != true` y `try { loop() } finally { dropWifi() }`. |
| **M4** | **parcial** | `onDestroy()` ya reinicia `Ride.live` ([RideService.kt:202](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideService.kt#L202)). Pendiente: `setUpdateCallback(callback)` sin executor principal ([L84](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideService.kt#L84)), `onRegistrationFailed` sin detener el ejercicio ([L171-173](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideService.kt#L171-L173)) y `delay(10_000)` aun si falla `endExerciseAsync()` ([L130-133](../../phone/wear/src/main/java/com/jjas/tools/wear/battery/RideService.kt#L130-L133)). |

### Hallazgos Altos nuevos

Ninguno (**0 hallazgos nuevos de severidad Alta**).

### Veredicto

**Sí, la app está lista en batería:** los tres bloqueadores Altos (`A1`, `A2`, `A3`) y `M3` están resueltos sin regresiones de severidad Alta, dejando solo ajustes Medios no bloqueantes (`M1`, `M2`, `M4`).

