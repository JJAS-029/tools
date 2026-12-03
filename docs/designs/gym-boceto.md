# Boceto: Gym en el reloj (KeepStrong)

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

## Batería
Igual que el resto: sin red durante la sesión, descansos sin servicios largos,
pantalla siempre negra (AMOLED).

## Decisiones (para ti)
1. ¿Opción 1 (guía) u opción 2 (registra en el reloj + progresión de pesos)?
2. ¿El gym va en la PC (monitor_cel) o en el repo `gym` como servidor aparte?
