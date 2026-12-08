# Boceto: Gym en el reloj (KeepStrong)

> **Retirado el 2026-12-07.** El desarrollador de KeepStrong publicó su app oficial para
> Wear OS (26.12.03), que sí guarda los entrenamientos de fuerza desde el reloj. Se quitó
> nuestro Gym del reloj (`wear/gym/`, menú y rutas) y de monitor_cel (`src/gym.js`,
> `/api/gym/hoy` y `/api/gym/sesion`). Este documento queda como historia. Las sesiones que
> ya se guardaron en `gym/stats/reloj_sesiones.json` siguen ahí.

KeepStrong (练练健身) no tiene app para Wear OS. Su API para agentes (skill
`keepstrong-training` 1.29.0, `https://lianlian.gzyunke.cn/api/v1/ai/...`) ya la usa
el repo `gym` (`eje.py` lee, `entrena.py` sube rutinas).

## Qué permite la API (revisado 2026-12-02)
| Sí | No |
|---|---|
| Leer entrenamientos hechos (con detalle serie por serie y descansos) | **Guardar un entrenamiento de fuerza terminado** |
| Leer el plan activo y **el entrenamiento de hoy** | |
| Crear/editar plantillas, planes por ciclo, agendar entrenamientos | |
| Fijar el **peso recordado** de un ejercicio para la próxima vez | |
| Registrar ejercicio como **calorías** y peso/grasa corporal | |

Reglas de la API: toda escritura se confirma antes con el usuario mostrando el
cambio completo; enviar `X-KeepStrong-Skill-Version` (hoy **1.29.0**; `eje.py` aún
manda 1.28.0 → si responde 426 hay que actualizarlo).

## Dónde vive la llave
La llave de la API **nunca va al reloj ni a un repo público**. La PC la tiene en el
`.env` de `gym`; monitor_cel pide «el entrenamiento de hoy» con ella y el reloj se lo
pide a monitor_cel con su token de siempre.

```
KeepStrong ◄── llave (PC, .env) ── monitor_cel /api/gym/hoy ◄── token del reloj ── Reloj
```

## Pantallas
```
 ╭──────────────────────╮      ╭──────────────────────╮      ╭──────────────────────╮
 │  Gym · Pierna A      │      │  Sentadilla          │      │   Descanso           │
 │  6 ejercicios        │  ─►  │  Serie 2 de 4        │  ─►  │   ◜ ▓▓▓▓░░ ◝  1:12   │
 │  ● Sentadilla 4×8    │      │  8 reps · 80 kg      │      │   Sig.: 8 × 80 kg    │
 │  ● Prensa 3×12       │      │  ‹ corona: kg/reps › │      │   [ Saltar ]         │
 │  [ Empezar ]         │      │  [ Hecha ✓ ]         │      ╰──────────────────────╯
 ╰──────────────────────╯      ╰──────────────────────╯   vibra al terminar el descanso
```
- Se descarga el entrenamiento **una vez al empezar**; durante la sesión no hay red.
- Descanso con vibración (tiempo del plan), solo con la pantalla activa o con una
  alarma única por descanso (sin servicio largo).

## Al terminar (la API no guarda la sesión): opciones
1. **Guía + registro en la app del teléfono:** el reloj solo guía y cuenta
   descansos; registras como siempre en KeepStrong. Lo más simple.
2. **El reloj registra y la PC hace lo que la API sí permite:**
   - fija el **peso de la próxima vez** por ejercicio (progresión automática);
   - guarda la sesión en `gym/mis_entrenamientos.json` para `analisis.py`;
   - opcional: registra las calorías del entrenamiento.
   KeepStrong no mostraría la sesión en su historial (limitación de la API).
3. Pedirle a KeepStrong una ruta para guardar entrenamientos (fuera de nuestro
   control).

## Decisión (2026-12-02): opción 4 «registro para copiar»
El reloj **baja la rutina de hoy, guía la sesión y anota todo**; al final muestra un
resumen pensado para **copiarlo a mano en la app de KeepStrong** del teléfono:

```
 ╭──────────────────────╮
 │  Pierna A · 2 dic    │
 │  15:04 → 15:52 (48m) │  hora de inicio, fin y duración
 │  Sentadilla          │
 │   80×8 · 80×8 · 82.5×7│  serie por serie: kg × reps
 │  Prensa              │
 │   140×12 · 140×12 ·… │
 │  [ Copiado ✓ ]       │  se queda en «Por copiar» hasta que lo marques
 ╰──────────────────────╯
```
- Lo que hiciste **distinto al plan** (peso, reps, series de más o de menos) se marca
  para que lo veas al copiar.
- Las sesiones quedan en una lista «Por copiar» en el reloj hasta que las marques.
- Además la PC puede guardarlas en `gym/mis_entrenamientos.json` para `analisis.py`
  y, si quieres, **fijar el peso de la próxima vez** (eso sí lo permite la API).

## Batería
Igual que el resto: sin red durante la sesión, descansos sin servicios largos,
pantalla siempre negra (AMOLED).

## Hecho (2026-12-02)
- monitor_cel: `GET /api/gym/hoy` (rutina de hoy, caché 10 min, nombres en español de
  `gym/entrena.py`) y `POST /api/gym/sesion` (→ `gym/stats/reloj_sesiones.json`), ambos
  con el token del reloj. La llave de KeepStrong se queda en `gym/.env`.
- Reloj (`wear/gym/`): menú **Gym** → rutina → **Empezar** → serie con −/+ de kg y reps
  (conserva el peso que subiste) → **Hecha** → descanso con cuenta regresiva y pantalla
  encendida, vibra al final → al terminar las series pasa al siguiente ejercicio →
  resumen con inicio→fin, kg×reps y ✎ en lo distinto al plan → **Copiado ✓** (mantener).
- La sesión a medias sobrevive si se cierra la app.
- **Semana sin conexión:** la PC manda hoy y los 6 días siguientes (calendario del ciclo y
  plantillas de KeepStrong); el reloj la guarda y cada día toma la suya sin la PC. En
  «Semana» puedes elegir otro día para hacerlo hoy. Al abrir Gym se actualiza si hay PC;
  «Actualizar rutina» se salta la caché de 10 min (para cuando cambias la rutina en `gym`).
- **Mucho tiempo sin la PC:** se repite el ciclo (7 días) con los últimos pesos bajados, con
  el aviso «Repitiendo el ciclo»; al conectarte se baja la semana nueva.
- **Libras ↔ kilos:** toca el peso para cambiar de unidad (−/+ de 5 lb en libras); cada
  ejercicio recuerda su unidad. Se guarda en kg para KeepStrong (70 lb → 31.75) y se
  conservan las lb: el resumen dice «31.75×10 (70 lb)». La conversión no cuenta como
  «distinto al plan» (tolerancia 0.15 kg).
- **Otra PC (p. ej. la del trabajo por Ethernet):** su «Zona con cobertura inalámbrica
  móvil» de Windows crea la red; el reloj se conecta, busca la PC (192.168.137.1) y se le
  escribe el token de esa PC. Para Gym esa PC necesita el repo `gym` con su `.env` junto a
  monitor_cel.

- **En cualquier orden (2026-12-03, tras la 1.ª sesión real):** lista «Ejercicios» en la
  sesión con ✓ «3/3», «1 de 3» o «Pendiente»; toca uno para hacerlo ya (máquina ocupada).
  Al completar un ejercicio pasa al siguiente **pendiente**. Toca el número de peso o reps
  para escribirlo o dictarlo; «⇄» abajo cambia kg/lb. «Descartar sesión» (mantener). Las
  sesiones hechas sin red se guardan en la PC solas al abrir Gym en casa.

## Pendiente
- Fijar el peso de la próxima vez en KeepStrong (opcional, con tu confirmación).
- Probar una sesión real en el gym.
