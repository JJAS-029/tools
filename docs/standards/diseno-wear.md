# Estándar de diseño UX (JJAS Tools · reloj y teléfono)

Para qué sirve: que la app se sienta **una sola**, coherente y clara en todas sus
herramientas, en la pantalla redonda del Galaxy Watch Ultra 2 (AMOLED) y en la app
compañera del teléfono. Complementa al [estándar de usabilidad](usabilidad-wear.md)
(flujos y errores): aquí se mira el **diseño**.

Severidad: **Alta** = confunde o rompe la coherencia en algo que se usa a diario;
**Media** = inconsistencia visible; **Baja** = pulido.

## D · Coherencia (una sola app)
- **D1 Patrones iguales para cosas iguales:** mismos componentes (lista, botón de acción,
  info, cabecera), mismos tonos (relleno = acción principal; tonal = normal; variante =
  secundario), mismo gesto para lo destructivo (mantener presionado) en todas las
  herramientas.
- **D2 Lenguaje y tono:** español claro y de tú en todas las pantallas; mismas palabras
  para lo mismo («Terminar», «Deshacer», «Guardar»…); sin mezclar inglés o jerga.
- **D3 Colores con significado fijo:** los colores de estado (verde bien, ámbar aviso,
  rojo urgente), los de Claude/Gemini y los oficiales (líneas del Metro) significan
  siempre lo mismo; el color nunca es la única pista.
- **D4 Iconografía:** un ícono = una idea en toda la app; íconos claros a tamaño reloj.

## J · Jerarquía visual
- **J1 Lo principal se nota primero:** cada pantalla tiene un dato o acción principal
  claramente más visible (tamaño/peso/color) que lo demás.
- **J2 Tipografía consistente:** pocos tamaños, usados con el mismo rol en todas las
  pantallas (número grande, título, subtítulo, nota).
- **J3 Densidad:** nada amontonado; el texto secundario no compite con el principal.

## R · Pantalla redonda y AMOLED
- **R1 Nada importante en los bordes** donde la curva recorta (texto, botones, QR).
- **R2 Fondo negro** salvo cuando el contenido lo pide (QR en blanco), y por el menor
  tiempo posible.
- **R3 Pantallas especiales** (QR, viaje, anillos, selectores con corona) se ven
  centradas, legibles y sin solaparse con la hora del sistema.

## A · Arquitectura de la información
- **A1 Menú claro:** nombres de herramientas que se entienden sin explicación, en un
  orden que refleje el uso (lo diario arriba), sin entradas muertas o «pronto».
- **A2 Profundidad mínima:** lo frecuente a 1–2 niveles; regresar siempre lleva a donde
  uno espera.
- **A3 Entradas desde fuera** (widgets, complicaciones, notificaciones) llevan a la
  pantalla correcta y se ven como parte de la misma app.

## T · Teléfono (app compañera)
- **T1 Mismo lenguaje visual** que el reloj (nombres, colores, tono) y propósito claro
  de cada tarjeta; nada que sobre de versiones anteriores.
