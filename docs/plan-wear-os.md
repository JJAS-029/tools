# Plan maestro: JJAS Tools en Wear OS (Galaxy Watch Ultra 2)

Última actualización: 2026-12-01. Sustituye a `roadmap.md` como plan vigente.
`roadmap.md` queda como historial del Huawei Watch Fit 3 (ya vendido).

## Estado (2026-12-01)
| | Qué | Estado |
|---|---|---|
| ✅ | Fase 0 · Menú, Baterías, Lugares, Koala espejo | hecho y probado en el reloj |
| ✅ | Fase 1 · Agentes (lee monitor_cel), avisos que vibran, Koala con mitad de código | hecho y probado |
| ✅ | Fase 3 · Widgets chicos y grandes (Koala, Agentes, Bici) | hecho y probado |
| ✅ | Fase 3 · Complicaciones (Claude libre, Bici, Koala) | instaladas; falta ponerlas en una carátula |
| ✅ | Extras · APK de pruebas 74 → 14 MB, ícono del Koala, cuotas como «% libre», «Se renueva» en dos líneas en el anillo | hecho |
| ✅ | Fase 7 · `watch/` a `legacy/`, README de Wear OS | hecho |
| ✅ | Contrato de datos del koala (monitor_cel 2026-12-01): cuotas como «% libre», Claude azul, ⚠ con ≤ 25 %, «Se renueva…» | hecho |
| ✅ | Fase 2 · Aprobar permisos de Claude desde el reloj | **probado con un permiso real** (2026-12-01): vibró y se aprobó desde el reloj |
| ✅ | Fase 4 · Bici automática: «Rodada» con GPS, detección de Samsung Health, aviso de carga | probado en casa (empieza, mide, «muy corta»); falta una rodada real. «Salí en bici» al teléfono queda pendiente |
| ✅ | Fase 5 · Voz: preguntarle a Claude, encargar tareas, libreta de ideas, `avisa` | **probado dictando desde el reloj** (2026-12-01): pregunta respondida en 5 s; falta probar una tarea con permiso |
| ✅ | Batería: 4 auditorías de Gemini (EGM) y 5 tandas de arreglos; veredicto «lista» | hecho (docs/auditorias) |
| ✅ | Fase 6 · Bici Kit: odómetro de rodadas y viajes, mantenimiento por km (aviso al registrar un viaje), checklist diario | hecho 2026-12-02 |
| 🗑️ | Gym (KeepStrong): retirado 2026-12-07, KeepStrong ya tiene app oficial para Wear OS que guarda las sesiones | ver docs/designs/gym-boceto.md |
| ✅ | Metro CDMX: rutas sin red, viaje con aviso al bajar (toque y alarma exacta), cobro automático y Tarjeta MI con saldo leído por NFC en el teléfono (Calypso, sin llaves) · QR con CLABE/enlaces | hecho 2026-12-07 · docs/designs/metro-boceto.md |
| ⬜ | Fase 6 · Mi jornada, Dividir cuenta, Anki | bocetos en docs/designs/fase6-bocetos.md |
| ⬜ | Fase 7 · Retirar la app de AppGallery, restaurar pantallas | pendiente |
| 🔎 | Por verificar · sueño de esta noche en el Koala, «Avisarme» con un turno real, vistas previas de los widgets | pendiente |

## Qué cambió con el Ultra 2
| | Fit 3 (lite JS) | Galaxy Watch Ultra 2 (Wear OS) |
|---|---|---|
| Segundo plano | ❌ | ✅ servicios, Health Services pasivo |
| Internet y Wi‑Fi propio | ❌ | ✅ (puede pedir Wi‑Fi aunque esté por Bluetooth) |
| Micrófono y voz | ❌ | ✅ dictado en el reloj |
| Carátula | ❌ | ✅ tiles y complicaciones |
| Teléfono | Wear Engine (solicitud a Huawei) | Data Layer de Google, sin permisos externos |

Muchas apps del Fit 3 sobran: ya vienen bien hechas en el Galaxy Watch. Este
plan se centra en **programación, agentes y el Koala espejo**.

## Repositorio
- **Un solo repo (`tools`).** El módulo `phone/wear` vive en el mismo proyecto
  Gradle que la app del teléfono porque comparten `applicationId` (lo pide el
  Data Layer).
- `watch/` (Huawei) se mueve a `legacy/huawei-watch/` con la etiqueta
  `huawei-fit3-final` antes del cambio, para poder recuperarlo.
- **`monitor_cel` sigue aparte**: es el servidor de la PC (Node, puerto 4747).
  El reloj es **un cliente más**, igual que el Moto G06 y el koala de VS Code.

## La idea central: un Koala, dos mitades
Hoy existen dos koalas que no se conocen:

| | Koala del reloj | Koala de la PC (`monitor_cel` + `koala_monitor`) |
|---|---|---|
| Comida | tus pasos contra la hora | tus commits (+30 por commit) |
| Energía | tu sueño menos el desgaste del día | lo que queda de tus cuotas de Claude y Gemini (5 h) |
| Ánimo | bici, meta cumplida, mimos | sube o baja según la energía, mimos |
| Sabe | si duermes | si Claude o Antigravity trabajan, si **Claude necesita permiso** |

**El Koala unificado** muestra las dos cosas en el reloj:
- **Cuerpo** (siempre, solo del reloj): pasos, sueño y bici.
- **Código** (cuando el reloj alcanza la PC por la red de la casa): commits,
  agentes trabajando y cuotas de IA. Fuera de casa muestra el último dato con su
  hora.
- Pose y texto: si un agente trabaja, el koala aparece «en la laptop». Si
  Claude necesita permiso, vibra y lo dice. Si las cuotas están por acabarse,
  aparece cansado.
- Los mimos del reloj se mandan a la PC (`POST /api/action {tipo:"accion",accion:"mimar"}`)
  para que los tres koalas los vean.

**Colores del reloj = monitor_cel (2026-12-02):** Claude terracota `#f49d73`
(semana en tono claro `#f8c4aa`), Gemini azul `#7cacf8`, ámbar `#f5cc53` con ≤ 25 %
libre, rojo `#f26868` con ≤ 10 %; barras del Koala por nivel como el panel (verde
`#6dd58c`, ámbar < 50, rojo < 25). Nota: el contrato de datos decía Claude azul y
Gemini naranja; se homologó con lo que muestra el panel del celular.

**Contrato:** todos los koalas siguen `docs/datos-compartidos.md` de
[koala_monitor](https://github.com/JJAS-029/koala_monitor) (copia en monitor_cel):
nadie consulta dos veces a Anthropic, `agy`, clima ni música; se revisa antes
`~/.claude/koala/compartido.json`. El reloj **nunca** consulta a Anthropic: solo
lee `/api/state` del servidor, así que ya lo cumple. Para verse igual que los
demás: cuotas como lo que queda, Claude azul `#3987e5`, Gemini naranja `#d95926`,
ámbar y «⚠» con ≤ 25 % libre, rojo con ≤ 10 %, «Se renueva 16:40» /
«Se renueva jue 26 19:39». Nada de tokens en `compartido.json` (importa en la
Fase 2).

`GET /api/state` del servidor ya entrega `necesidades`, `trabajando`, `claude`,
`antigravityActivo`, `claudeNecesita`, `uso.cinco/semana` (%), `rutina` y
`musica`. Para leerlo **no hay que cambiar nada en `monitor_cel`**.

## Fases

### ✅ Fase 0: base (hecha)
Menú M3 Expressive, Baterías (bici y reloj), Lugares (GPS, brújula, Maps) y
Koala espejo (pasos y sueño de Health Services, bici y mimos). 15 pruebas.

### ✅ Fase 1: el reloj se conecta a la PC (hecha 2026-12-01)
1. **Conexión**: el reloj busca el puerto 4747 en su red Wi‑Fi (/24) y guarda
   la IP; si la PC cambia de IP (DHCP), la vuelve a buscar sola (máx. cada
   2 min). También se puede escribir o mandar por adb (`--es server`).
   `*.local` no resuelve en el reloj. Pide Wi‑Fi con `requestNetwork` y, en
   Android 17, el permiso `ACCESS_LOCAL_NETWORK` («dispositivos cercanos»).
2. **Pantalla «Agentes»**: quién trabaja (Claude o Antigravity) y desde cuándo,
   cuotas de 5 h y de la semana con su reinicio, y tokens de hoy.
3. **Avisos que vibran** («Avisarme»): «Claude terminó (12 min)» y «Claude te
   necesita: …». Servicio en primer plano: cada 10 s si un agente trabaja, cada
   minuto si no; se apaga solo tras 2 h sin actividad.
4. **Koala unificado** (sección anterior), con un renglón «Código» en
   «Tu día lo alimenta».
- Pruebas: interpretar `/api/state` con un JSON de ejemplo y la fórmula de
  cuerpo + código.

### ✅ Fase 2: aprobar desde la muñeca (hecha 2026-12-01)
```
Claude va a pedir permiso ──► hook PermissionRequest (~/.claude/koala/koala-permiso.py)
        │ POST /api/permiso (solo localhost)            ▲ allow / deny (o nada → pregunta en la PC)
        ▼                                               │ GET /api/permiso/<id> cada 0.5 s, máx. 30 s
monitor_cel (src/permisos.js) ── /api/state: permiso ──► reloj: vibra «Claude pide: Bash · npm test»
        ▲                                                          │ Permitir / Denegar
        └──────────── POST /api/permiso/responder + X-Koala-Token ◄┘
```
- **Por qué el hook nuevo:** `Notification` («necesita») ya avisaba, pero llega
  ~6 s tarde y no puede responder; `PermissionRequest` sí puede decir allow/deny.
  El reloj vibra una sola vez aunque lleguen los dos.
- **Token** en `~/.claude/koala/reloj-token` (8 letras, nunca en `compartido.json`
  ni en GitHub). En el reloj: Agentes → Token del reloj (o adb `--es token`).
  5 tokens malos bloquean esa IP 10 min.
- **Solo espera si el reloj escucha** (leyó `/api/state` con su token en los
  últimos 45 s); si no, el hook sale al instante. Sin respuesta en 30 s o sin
  servidor → Claude pregunta en la PC como siempre.
- Mientras Claude trabaja y hay token, el reloj revisa cada 2.5–3 s.
- Probado con un permiso real: el reloj vibra y «Permitir» llega a Claude.
  La tarjeta sale hasta arriba de Agentes (la lista sube sola) y la
  notificación se borra si respondes en la PC o la petición vence.

### ✅ Fase 3: widgets y complicaciones (hecha 2026-12-01)
- **Widgets de Wear OS 7** (Glance Wear + Remote Compose, alfa): chico 2x1 y
  grande 2x2, varios por página en el Galaxy; en relojes viejos se ven como tile.
  Koala (cara, frase y 3 barras), Agentes (anillo con % libre de 5 h) y Bici
  (anillo, km y «cargar ~jue»). Tocan → abren su pantalla.
- **Complicaciones** (gauge o texto corto): Claude libre, Bici y Koala
  (promedio de sus 3 barras).
- Se actualizan solos: viaje en bici, pasos nuevos o cambio de agente.

### ✅ Fase 4: bici automática (hecha 2026-12-01)
- **«Rodada»** (Bici → Empezar rodada): ejercicio BIKING de Health Services con
  GPS (distancia y velocidad), sigue con la pantalla apagada (servicio en primer
  plano tipo location). Al terminar, los km reales van a Baterías (`bikeAddKm`;
  menos de 0.2 km no cuenta) y alegran al Koala.
- **Automático**: si otra app (Samsung Health) lleva un ejercicio de bici, el
  reloj lo nota por `UserActivityInfo` (EXERCISE + BIKING + OTHER_APP) y descuenta
  la distancia del día (`DISTANCE_DAILY`) recorrida mientras tanto. Por probar:
  no se sabe si Samsung Health usa Health Services.
- **Hallazgo 2026-12-02:** en el Galaxy, Health Services entrega pasos y
  distancia en **0** a otras apps (Samsung Health no los comparte), pero **sí**
  avisa EXERCISE + BIKING + OTHER_APP al empezar y terminar un ciclismo de Samsung
  Health (probado). Por eso: al empezar, el reloj escucha el GPS en modo
  **pasivo** (`ShadowRide`, `PRIORITY_PASSIVE`: no prende el GPS, usa las
  ubicaciones que ya pide Samsung Health) y suma la distancia (`addFix`: descarta
  > 30 m de precisión, < 3 m y saltos > 90 km/h). Necesita ubicación «todo el
  tiempo» (Rodada → Activar automático; ya concedido). **Probado en casa
  (2026-12-02):** detectó el ciclismo de Samsung Health, recibió sus ubicaciones
  en pasivo y sumó 4 m (no se registra: < 0.2 km). Falta una ruta real. Si queda
  muy corto: plan B = leer la ruta de Samsung Health por Health Connect en una
  app del teléfono **básica** (solo eso + Data Layer al reloj).
- **Koala sin pasos (decisión 2026-12-02):** Health Services da 0 pasos y contarlos
  con el sensor necesitaba alarmas. Se quitaron pasos, meta y alarma. Ahora: comida =
  viajes en bici del día (0 = 30, 1 = 65, 2+ = 100) mezclados 50/50 con los commits
  (Koala de la PC); energía = sueño (+ cuotas); ánimo = bici, mimos (+ PC). Health
  Services solo avisa dormir/despertar/ejercicio (`dataType=[]`): costo cero.
- **Aviso «Carga la bici»** una sola vez al bajar al 25 %.
- Pendiente: «Salí en bici» → teléfono (modo seguro) cuando se reinstale la app
  del teléfono.

Idea original:
- Health Services detecta recorridos en bici (`ExerciseInfo` / estado
  `USER_ACTIVITY_EXERCISE`) y descuenta los km de Baterías al terminar. Ya no
  hay que tocar «Trabajo».
- «Salí en bici» desde el reloj → Data Layer → modo seguro del teléfono (aviso
  a tu mamá). Requiere volver a instalar la app del teléfono.
- Recordatorio de cargar la bici cuando baje del 25 %.

### ✅ Fase 5: voz y agentes (hecha 2026-12-01)
Cómo quedó (monitor_cel `src/voz.js`, `scripts/avisa.py`; reloj: Agentes → Voz):
- Dictas o escribes en el reloj (teclado/micrófono de Wear OS) → `POST /api/voz`
  con el token → la PC corre `claude -p` en el repo elegido (lo dictado va por
  stdin, nunca en el comando) → la respuesta llega como notificación y en la
  pantalla. Un trabajo a la vez.
- Pregunta: solo Read/Grep/Glob, máx. 3 frases (probado: 5 s). Tarea: herramientas
  normales; lo que pida permiso llega al reloj (Fase 2). Idea: a
  `<repo>/docs/ideas.md`. «Repo: …» cambia entre las carpetas con `.git`.
- `avisa`: `python ~/.claude/koala/avisa.py npm test` → ✅/❌ y duración en el reloj.
- **Agente** (2026-12-01): «Agente: Auto / Claude / Gemini». Auto = Claude, salvo
  que le quede ≤ 25 % de 5 h y Gemini tenga más. Gemini corre con `agy -p` (sin
  shell; modo `plan` en preguntas, `accept-edits` en tareas).
- **Seguir**: continúa la última conversación con el mismo agente y repo
  (`claude --resume` / `agy --conversation`). Probado con los dos.
- **Varias PCs**: el reloj guarda cada PC por su nombre (`sistema.host`) con su
  IP y su token. «Buscar la PC» actualiza la conocida o agrega la nueva; si la
  actual no contesta, prueba las otras. «PC: …» cambia a mano. Para la PC del
  trabajo: misma red Wi‑Fi que el reloj y visto bueno de sistemas.
- Las conversaciones se guardan en la PC que las corrió
  (`~/.claude/projects/…`; `claude --resume` en el repo). No aparecen en claude.ai.

Idea original:
- **Pregúntale a Claude**: dictas en el reloj, el servidor de la PC corre
  `claude -p "…"` con tu suscripción (no hace falta una llave de API en el
  reloj) y regresa un resumen corto.
- **Encárgale una tarea**: igual, pero en un repo elegido (por ejemplo «corre
  las pruebas de tools»). Avisa al terminar con la vibración de la Fase 1.
- **Libreta de ideas**: lo que dictes se agrega a `docs/ideas.md` del repo que
  elijas.
- **«Avísame cuando termine»**: `avisa` en la terminal vibra el reloj con ✅ o
  ❌ al acabar un comando largo.

### Fase 6: lo del Fit 3 que vale la pena pasar
| Pasa | Por qué |
|---|---|
| Metro CDMX + Tarjeta MI | no hay una buena para Wear OS; los datos ya existen |
| Bici Kit (mantenimiento por km, checklist) | se conecta con Baterías y la bici automática |
| Mi jornada (dinero ganado, costo de junta) | rápida y útil |
| Contador / agua | el Koala de la PC ya tiene meta de agua (`rutina.agua`): se sincroniza |
| Dividir la cuenta, Para decidir, QR | rápidas, solo reloj |
| Anki | mejor conectado a AnkiDroid por Data Layer |

**No pasan:** Pomodoro y HIIT (ya tienes una app), Hoy No Circula, Música,
Spotify, Cámara, Now Brief, teclado con la corona, hora en vibraciones,
prueba de sensores y Simón (el Galaxy Watch ya los trae o no se usan).

### Fase 7: limpieza
- ✅ README orientado a Wear OS y `watch/` a `legacy/huawei-watch/`
  (etiqueta `huawei-fit3-final`).
- Retirar la app de AppGallery.
- Restaurar la pantalla: reloj `screen_off_timeout 15000` y teléfono
  `svc power stayon false`.

## Riesgos
| Riesgo | Plan |
|---|---|
| El reloj no alcanza la PC estando por Bluetooth | pedir Wi‑Fi (`requestNetwork`); si no, pasar por el teléfono con el Data Layer |
| `*.local` no resuelve en el reloj | NSD de Android o IP fija guardada |
| Consultar seguido gasta batería | consultas espaciadas, y solo frecuentes mientras un agente trabaja |
| Aprobar permisos a distancia es delicado | token, solo red local, y la PC conserva la última palabra si no hay respuesta |
| Detectar la bici sin abrir un ejercicio | probar el estado pasivo; si no, un botón «Bici» que abre un ejercicio corto |
