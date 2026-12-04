# Estándar de usabilidad (Wear OS · JJAS Tools)

Para qué sirve: que cada pantalla del reloj se entienda **de un vistazo** y se use
**con una mano, en movimiento y con sudor** (gym, bici, caminando), sin errores que
cuesten datos. Un solo usuario, en español, Galaxy Watch Ultra 2 (pantalla redonda
AMOLED, corona giratoria, sin teclado cómodo).

Severidad: **Alta** = puede perder o registrar mal datos, o deja al usuario atorado;
**Media** = lo frena o lo confunde a menudo; **Baja** = pulido.

## U · Un vistazo
- **U1 Lo importante arriba.** El dato o acción principal se ve sin hacer scroll al
  abrir la pantalla (y al volver de un descanso/aviso).
- **U2 Texto corto.** Títulos de ≤ 2 líneas; subtítulos de 1 línea. Nada se corta en
  medio de un número o se aplasta contra los botones. Sin jerga técnica.
- **U3 Números legibles.** Cifras con unidades y redondeo humano (31.8 kg, 7.5 km, 1:05);
  nada de 34.020000 ni unidades mezcladas sin aviso.
- **U4 Estado visible.** Siempre se sabe en qué paso va (serie 2 de 3, descansando,
  sin PC, guardado ✓). Lo hecho se distingue de lo pendiente.

## T · Toque y entrada
- **T1 Blancos grandes.** Botones ≥ 48 dp y separados; nada importante pegado al
  borde redondo donde se recorta.
- **T2 Escribir es el último recurso.** Primero valores sugeridos, −/+, corona o
  elegir de una lista; el teclado/dictado solo como opción.
- **T3 Retroalimentación.** Cada acción responde al instante (háptica, cambio visible
  o aviso corto). Acciones largas muestran «cargando…» y su resultado.
- **T4 Corona.** En pantallas de lista o de ajustar un valor, la corona hace algo útil
  (scroll como mínimo).

## E · Errores y datos
- **E1 Lo destructivo se confirma** (mantener presionado o confirmar) y lo que se
  puede deshacer, se puede deshacer (deshacer serie, quitar viaje).
- **E2 Nada se pierde.** Si la app se cierra, se apaga la pantalla o no hay red, el
  trabajo a medias se conserva y lo pendiente se reintenta solo.
- **E3 Errores en palabras del usuario** con qué hacer («No respondió la PC: revisa
  que esté prendida»), nunca códigos o silencio.
- **E4 Datos coherentes.** Lo que se muestra y lo que se guarda/manda coincide
  (unidades, fechas, totales); no hay dos formas de leer el mismo dato.

## N · Navegación
- **N1 Siempre hay salida.** Deslizar atrás funciona y lleva a un lugar con sentido;
  nunca a una pantalla vacía o de un flujo ya terminado.
- **N2 Pocos pasos.** Lo frecuente (registrar serie, aprobar permiso, registrar viaje)
  a ≤ 2 toques desde que abres la pantalla o desde el widget/notificación.
- **N3 Consistencia.** Mismos patrones en todas las herramientas (colores de tono,
  mantener-presionado para lo destructivo, ubicación de «Actualizar»).

## C · Contexto de uso
- **C1 En movimiento.** Lo que se usa entrenando o en la bici funciona sin mirar fijo:
  vibración en los momentos clave, pantalla encendida solo cuando hace falta.
- **C2 Sin la PC/teléfono.** Lo que puede funcionar sin red, funciona, y dice claro
  qué falta y cuándo se sincroniza.
- **C3 Accesibilidad básica.** Contraste suficiente sobre negro, `contentDescription`
  en íconos que son botones, nada que dependa solo del color.
