# Estándar: seguridad del control remoto de agentes (reloj ↔ PC)

El reloj (JJAS Tools, `phone/wear`) puede **aprobar permisos de Claude Code** y
**mandar preguntas o tareas** que la PC ejecuta con `claude -p` o `agy -p`
(servidor monitor_cel en la PC, red local, puerto 4747). Este estándar dice qué
debe cumplir para que nadie más pueda usarlo. Lo usa el revisor
[auditor_seguridad](../reviewers/auditor_seguridad.md).

## 1. Autenticación
- **S1.** Toda acción que cambie algo en la PC (responder un permiso, mandar voz,
  acciones del Koala) exige el token del reloj. Falla: una ruta que acepta
  acciones sin token.
- **S2.** El token es aleatorio (≥ 8 caracteres de un alfabeto ≥ 30), se compara
  en tiempo constante, se guarda fuera de lo que se comparte o sube (nunca en
  `compartido.json`, logs ni el repo) y hay bloqueo tras intentos fallidos.
- **S3.** Las rutas que solo debe usar el hook de la propia PC aceptan
  únicamente `localhost`. Falla: confiar en cabeceras que el cliente controla.

## 2. Ejecución
- **S4.** Lo dictado nunca se interpreta como comando de shell. Falla: texto del
  usuario dentro de una línea de comandos con `shell: true` o sin escapar.
- **S5.** Las preguntas solo pueden leer; las tareas que piden permiso pasan por
  el flujo de aprobación. Falla: modos que se saltan permisos sin que el usuario
  lo sepa.
- **S6.** Un solo trabajo a la vez y con tiempo máximo.

## 3. Datos y red
- **S7.** El servidor no expone secretos ni datos de más en rutas sin token
  (`/api/state`, `/events/reloj`). Señalar qué datos ve cualquiera en la red local.
- **S8.** Tráfico en claro (HTTP) en la red local: documentar el riesgo y qué
  podría hacer alguien en la misma red (escuchar el token, repetir peticiones).
- **S9.** Entradas acotadas: tamaños máximos de cuerpo, texto y campos.

## 4. Reloj
- **S10.** El reloj guarda el token solo en su almacenamiento privado; no lo
  muestra ni lo registra en logs; los receptores y servicios no están exportados
  sin necesidad.

## Severidad
- **Alta:** alguien en la red local (o una página web, o otra app) puede aprobar
  permisos o ejecutar algo en la PC.
- **Media:** fuga de datos o del token con esfuerzo moderado.
- **Baja:** endurecimiento recomendado.
