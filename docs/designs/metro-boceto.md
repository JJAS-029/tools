# Boceto: Metro CDMX + Tarjeta MI (Galaxy Watch)

Detalle del punto 1 de [fase6-bocetos.md](fase6-bocetos.md). Sin red: todo vive en
el reloj. Origen: `legacy/huawei-watch/.../common/metrodata.js` (12 líneas, 195
estaciones, `findRoute`, `FARES`, Tarjeta MI) y las páginas `metro`, `metroline`,
`metrocard`.

## Flujo

```
 Menú ─► Metro CDMX ─┬─► Elegir origen ─► Elegir destino ─► Ruta ─► En viaje
                     └─► Tarjeta MI
```

### 1. Inicio
```
 ╭──────────────────────╮
 │      Metro CDMX      │
 │  ★ Casa → Trabajo    │  favoritos (máx. 3, mantener presionado = borrar)
 │  ★ Trabajo → Casa    │
 │  ● Origen      ▸     │
 │  ● Destino     ▸     │
 │  💳 Tarjeta MI $46   │
 ╰──────────────────────╯
```
- Los **favoritos** cubren el 90 % del uso: un toque y sale la ruta.
- La última ruta usada aparece arriba («Repetir: Zapata → Tacubaya»).

### 2. Elegir estación (195 en una pantalla redonda)
Dos pasos con la **corona**:
```
 ╭──────────────────────╮      ╭──────────────────────╮
 │   ● L1  ● L2  ● L3   │      │      Línea 3         │
 │   ● L4  ● L5  ● L6   │  ─►  │   ‹ Etiopía ›        │  Picker con la corona
 │   ● L7  ● L8  ● L9   │      │    Eugenia           │
 │   ● LA  ● LB  ● L12  │      │   [ Elegir ]         │
 ╰──────────────────────╯      ╰──────────────────────╯
```
- Botones de línea con su color oficial (ya vienen en `LINES`).
- Recientes arriba del selector de línea.
- (Futuro) «Cerca de mí»: necesitaría coordenadas de las 195 estaciones y una
  sola lectura de GPS; fuera de esta versión.

### 3. Ruta
```
 ╭──────────────────────╮
 │  Zapata → Tacubaya   │
 │  ● L3 dir. Indios V. │  color de la línea, dirección = terminal
 │    4 est. · Balderas │
 │  ⇄ Transbordo        │
 │  ● L1 dir. Observat. │
 │    3 est.            │
 │  ≈ 17 min · 7 est.   │
 │  [ Empezar viaje ]   │
 │  ☆ Guardar favorito  │
 ╰──────────────────────╯
```
- `findRoute` (BFS) portado a `MetroData.kt` con pruebas JUnit (rutas sin
  transbordo, con uno y con dos; misma estación; estación desconocida).
- Tiempo estimado: ~2 min por estación + 4 min por transbordo.

### 4. En viaje
```
 ╭──────────────────────╮
 │   ◜ ▓▓▓▓░░░ ◝        │  anillo = estaciones recorridas / total
 │   Siguiente:         │
 │   Insurgentes        │
 │   faltan 3 · L1      │
 │  [ Llegué a la sig. ]│  toque = avanzar una (bajo tierra no hay GPS)
 │  Terminar            │
 ╰──────────────────────╯
```
- **Aviso al bajar** (vibración larga una estación antes) de dos formas:
  - **manual:** el toque «Llegué a la siguiente» avanza; vibra al quedar una;
  - **por tiempo:** una sola alarma inexacta (`setAndAllowWhileIdle`) a la hora
    estimada de la penúltima estación; se cancela al terminar. Sin GPS, sin
    servicio en primer plano.
- Transbordo: vibración corta «Cambia a la L1 en Balderas».
- Botones grandes: se usa caminando y con el tren en movimiento.

### 5. Tarjeta MI
```
 ╭──────────────────────╮
 │   💳 $46.00          │
 │   9 viajes de Metro  │
 │  [ Metro  −$5 ]      │  FARES: Metro 5, Metrobús 6, Cablebús 7, Tren L. 3
 │  [ Metrobús −$6 ]    │
 │  Recargar ▸          │  Picker con la corona: +$20 … +$500
 │  Deshacer            │
 ╰──────────────────────╯
```
- Aviso cuando alcanza para menos de 2 viajes (una vez).
- «Empezar viaje» puede cobrar el Metro solo (opción, apagada por defecto).
- **Complicación** opcional: saldo de la Tarjeta MI (solo por empuje).

## Batería
Cero red y cero sensores. Lo único: la alarma única del aviso por tiempo durante
un viaje. Cumple el [estándar](../standards/bateria-wear.md) (U1/D1/D2).

## Archivos
- `metro/MetroData.kt` (líneas, colores, `findRoute`, tarifas) + `MetroDataTest`.
- `metro/MetroRepo.kt` (favoritos, recientes, saldo, viaje en curso).
- `metro/MetroScreens.kt` (inicio, líneas, estación, ruta, en viaje, tarjeta).
- `metro/MetroAlarm.kt` (alarma única del aviso).

## Decisiones abiertas (para ti)
1. ¿Aviso al bajar **manual**, **por tiempo** o **ambos**? (Boceto: ambos.)
2. ¿«Empezar viaje» cobra la tarjeta automáticamente?
3. ¿Qué favoritos fijos de inicio? (sin datos personales en el repo: se crean en
   el reloj).
