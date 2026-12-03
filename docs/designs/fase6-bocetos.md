# Bocetos: Fase 6 (lo del Fit 3 que pasa al Galaxy Watch)

Borrador para decidir qué y cómo antes de programar. Cada pantalla sigue el
[estándar de batería](../standards/bateria-wear.md): nada de red ni sensores con
la pantalla apagada, nada de alarmas periódicas. Código de origen en
[`legacy/huawei-watch`](../../legacy/huawei-watch/entry/src/main/js/MainAbility/).

## 1. Metro CDMX + Tarjeta MI  ⭐ recomendado primero
**Qué hace:** eliges origen y destino con la corona; te da la ruta con
transbordos, número de estaciones y tiempo aproximado. Opcional: avisa (vibra) una
estación antes de bajar. Muestra el saldo que anotaste de la Tarjeta MI.

```
 ╭──────────────────────╮      ╭──────────────────────╮
 │       Metro CDMX     │      │  Zapata → Tacubaya   │
 │  ● Origen  Zapata  ▸ │      │  ● L3  4 est.  Centro│
 │  ● Destino Tacubaya ▸│      │  ⇄ Transbordo Balderas│
 │  [  Buscar ruta  ]   │      │  ● L1  4 est.        │
 │  Tarjeta MI: $46     │      │  ≈ 18 min · 8 est.   │
 ╰──────────────────────╯      │  [ Avisarme al bajar ]│
                               ╰──────────────────────╯
```
- **Datos:** `metrodata.js` (12 líneas, 195 estaciones, colores) → `MetroData.kt`
  con pruebas JUnit de rutas (BFS con costo de transbordo).
- **Batería:** cero red. «Avisarme al bajar» es lo único caro: usaría GPS
  balanceado solo durante el viaje (no hay señal bajo tierra), así que mejor
  **por tiempo**: ~2 min por estación con una sola notificación programada
  (alarma exacta única, no periódica).
- **Esfuerzo:** medio (los datos ya están; la ruta y la UI son nuevas).

## 2. ~~Agua 💧~~ (descartada 2026-12-02)
**Qué hace:** un vaso por toque; anillo de la meta diaria. El servidor ya tiene
`rutina.agua` / `metaAgua` y la acción `{tipo:"agua"}`: el mismo conteo en la PC,
VS Code y el reloj, y alimenta al Koala.

```
 ╭──────────────────────╮
 │      ◜ ▓▓▓▓▓░░ ◝     │   anillo = vasos / meta
 │         3 / 8        │
 │   [ + Un vaso ]      │
 │   Deshacer           │
 ╰──────────────────────╯
```
- **Batería:** un POST por toque (con su propio Wi‑Fi, como el dictado). Si no
  hay PC, se guarda y se manda luego.
- **Esfuerzo:** bajo. Puede ir dentro de «Koala y agentes» como una fila más.

## 3. Bici Kit 🔧 ✅ (hecho 2026-12-02)
**Qué hace:** mantenimiento por km (cadena, frenos, llantas) usando los km reales
de Baterías y Rodada; checklist rápido antes de salir.

```
 ╭──────────────────────╮
 │      Bici Kit        │
 │  Cadena   ▓▓▓▓▓░ 82% │  "lubricar en 60 km"
 │  Frenos   ▓▓░░░░ 35% │
 │  Llantas  ▓▓▓▓▓▓ ok  │
 │  [ ✓ Checklist ]     │
 ╰──────────────────────╯
```
- **Datos:** suma de `trips` y rodadas desde cada servicio; intervalos editables.
- **Batería:** cero (solo cálculo al abrir). Aviso cuando toque servicio, al
  registrar un viaje (sin alarmas).
- **Esfuerzo:** bajo-medio.

## 4. Mi jornada 💰
**Qué hace:** anillo del turno (entrada → salida), dinero ganado en vivo y
«costo de junta» (cronómetro × personas × sueldo).

```
 ╭──────────────────────╮
 │   ◜ ▓▓▓▓▓▓░░░ ◝      │   9:00 → 17:00
 │      $612 hoy        │
 │   faltan 2 h 10 min  │
 │   [ Costo de junta ] │
 ╰──────────────────────╯
```
- **Datos:** `workcalc.js` → `WorkCalc.kt` (pruebas portadas).
- **Batería:** el número «en vivo» solo con la pantalla visible (`WhileVisible`,
  cada 30 s); complicación con el % del turno por empuje.
- **Esfuerzo:** bajo.

## 5. Dividir la cuenta / propina 🧾
**Qué hace:** total con la corona, propina (10/15/20 %) y número de personas.
- **Batería:** cero. **Esfuerzo:** muy bajo.

## 6. QR 💸
**Qué hace:** QR a pantalla completa y brillo alto: CLABE para cobrar, contacto,
Wi‑Fi. Se generan en el reloj (ZXing core, sin red).
- **Ojo:** los datos (CLABE, teléfono) son personales → solo en el reloj, **nunca
  en el repo** (el repo es público).
- **Batería:** cero salvo el brillo mientras se muestra. **Esfuerzo:** bajo.

## 7. Anki 🃏
**Qué hace:** repasar tarjetas con dos toques (sabía / no sabía).
- **Mejor conectado a AnkiDroid** del teléfono por Data Layer → depende de la
  app del teléfono (pendiente). Versión rápida: mazo local de prueba.
- **Esfuerzo:** medio-alto con AnkiDroid; bajo con mazo local.

## Orden sugerido
1. **Metro CDMX** (lo más útil y no hay una buena app).
2. **Agua** (rápido y alimenta al Koala de todos lados).
3. **Bici Kit** (aprovecha Rodada y Baterías).
4. Mi jornada, Dividir cuenta, QR.
5. Anki cuando regrese la app del teléfono.

## Menú resultante
Baterías · Lugares · Koala y agentes · **Metro CDMX** · **Bici Kit** ·
**Mi jornada** · Más (Cuenta, QR, Anki). El agua vive en «Koala y agentes».
