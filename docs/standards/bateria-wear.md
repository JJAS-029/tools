# Estándar: batería y eficiencia en Wear OS (JJAS Tools)

Lo que debe cumplir la app del Galaxy Watch Ultra 2 (`phone/wear`). Lo usa el
revisor [auditor_bateria](../reviewers/auditor_bateria.md). Cada regla dice qué
se revisa y qué cuenta como falla. La meta: **gastar lo menos posible de pila
sin perder lo que el usuario sí usa**.

## 1. Radio (Wi‑Fi, red)
- **R1. Nada de sondeo fijo y corto con la pantalla apagada.** Consultar la red
  cada pocos segundos mantiene el radio despierto. Falla: un ciclo `while` con
  `delay` < 30 s que sigue con la pantalla apagada, salvo que haya una razón
  escrita (por ejemplo, un permiso que Claude espera 30 s) y un límite de tiempo.
- **R2. Pedir Wi‑Fi (`requestNetwork`) solo el tiempo justo.** Mantener una
  `NetworkCallback` activa impide que el reloj apague el Wi‑Fi. Falla: pedirlo
  al abrir una pantalla y soltarlo solo al cerrarla, si la pantalla puede quedar
  abierta sin uso; o pedirlo desde un servicio largo sin soltarlo entre lecturas.
- **R3. Empujar mejor que preguntar.** Si el servidor puede avisar (SSE, push),
  preferirlo al sondeo. Falla: sondear algo que ya tiene canal de avisos.
- **R4. Tiempos de espera cortos y reintentos con espera creciente.** Falla:
  reintentar a ritmo fijo cuando la PC no responde.
- **R5. Barridos de red raros.** Buscar la PC en toda la red (254 conexiones)
  es caro. Falla: barrer más de una vez cada varios minutos o sin que el usuario
  lo pida.

## 2. Despertares (CPU)
- **D1. Alarmas inexactas.** Falla: `setExact*` o alarmas `*_WAKEUP` frecuentes
  sin necesidad.
- **D2. Servicios en primer plano con fin.** Cada servicio largo debe tener una
  condición de parada. Falla: un servicio sin límite de tiempo ni de inactividad.
- **D3. Sin wakelocks propios** salvo justificados y con tiempo máximo.
- **D4. Trabajo en lote.** Juntar lecturas en un solo despertar. Falla: varias
  alarmas o temporizadores que despiertan por separado para cosas que podrían ir
  juntas.

## 3. Sensores y ubicación
- **S1. Todo sensor se apaga.** Cada `registerListener` tiene su
  `unregisterListener` (también al cancelar). Falla: un listener que puede
  quedar vivo.
- **S2. GPS solo cuando aporta.** Alta precisión solo con la pantalla abierta o
  en una rodada; en segundo plano, `PRIORITY_PASSIVE` o nada. Falla: alta
  precisión en segundo plano sin una rodada activa.
- **S3. Frecuencia mínima útil.** Falla: `SENSOR_DELAY_FASTEST/GAME` o
  intervalos de ubicación más rápidos de lo que muestra la pantalla.

## 4. Pantalla y UI (Compose)
- **U1. Nada anima con la pantalla apagada o en ambiente.** Falla: un bucle de
  animación (`while(true){ delay(...) }`) que sigue con la app en segundo plano.
- **U2. Recomposiciones baratas.** Falla: estado que cambia cada segundo y
  recompone una lista entera cuando solo cambia un número.
- **U3. Fondo negro (AMOLED).** Falla: fondos claros grandes.

## 5. Widgets, tiles y complicaciones
- **W1. Actualizar solo si cambió algo.** Falla: pedir actualización de widgets
  o complicaciones en cada lectura aunque el valor sea igual.
- **W2. Sin red dentro de un widget** salvo con tiempo corto y datos guardados de
  respaldo. Falla: un widget que espera la red varios segundos en cada dibujo.
- **W3. Periodos de actualización largos** (≥ 10 min) salvo justificación.

## 6. Datos y almacenamiento
- **A1. Escrituras agrupadas.** Falla: `SharedPreferences.apply()` en cada
  lectura de un sensor o de la red aunque el dato no cambió.
- **A2. Nada de JSON grande en cada lectura** si no se usa.

## 7. Cómo medir
- **M1. Hay forma de comprobarlo.** Cada cambio de eficiencia debe poder
  verificarse (`dumpsys batterystats`, `dumpsys alarm`, `dumpsys jobscheduler`,
  Battery Historian, registros). Falla: una optimización que no se puede medir.

## Severidad
- **Alta:** gasta pila de forma continua (radio o GPS en segundo plano, servicio
  sin fin, sondeo corto con pantalla apagada).
- **Media:** gasta en ráfagas evitables (actualizaciones de más, escrituras de
  más, barridos).
- **Baja:** detalle de UI o de estilo con poco efecto en la pila.
