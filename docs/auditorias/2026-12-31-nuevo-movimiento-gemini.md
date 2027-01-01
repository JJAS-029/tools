# Auditoría: nuevo movimiento y clima de respaldo (Gemini, 2026-12-31)

Revisión de solo lectura (`agy --mode plan`) del commit e2fad72: `AddTxDialog`, `AccCarousel`, `AccCard` (MoneyScreen.kt) y `metNo`/`wmo`/`weather` (Brief.kt). 23 puntos.

## Qué se corrigió

| # | Punto | Arreglo |
|---|---|---|
| 1 | Expresión `120+35` casi invisible | Color legible; si no tiene sentido sale en rojo con «(revísalo)» |
| 2 | «tendrá» en verde al abrir un movimiento sin cambios | «sin cambio» en gris; la cuenta que deja un movimiento editado también muestra cómo queda |
| 3 | Negativos como `$-150.00` | `−$150.00` en saldos y monto |
| 4 | Sin categorías: pantalla vacía | Aviso de que sin categoría no cuenta en el mes ni en gráficas |
| 5 | El respaldo no alcanzaba a contestar | Más tiempo total, MET con tiempos cortos, no se espera la calidad del aire si Open-Meteo falló |
| 6 | MET sin datos borraba el último clima bueno | Sin datos → se usa el último guardado; de noche, las próximas 24 h |
| 7 | Temperatura de hace 1–2 h y lluvia «0 %» inventada | Punto más cercano a ahora; sin dato de lluvia no se muestra porcentaje |
| 8 | User-Agent sin referencia, errores silenciados, JSON malo de Open-Meteo no activaba respaldo | User-Agent con el repo, se registra el fallo, el parseo va dentro del respaldo |
| 9 | Intercambiar no movía el carrusel; botón apagado parecía activo | Se desplaza a la cuenta elegida; gris cuando no aplica |
| 10 | `amountTo` conservado al cambiar el origen; una sola cuenta | Se compara también el origen; aviso «necesitas dos cuentas» |
| 11 | Doble toque guardaba dos veces | Bandera `saving` |
| 12 | Botones chicos | ✕ y 🗑 de 48 dp, pestañas e intercambiar de 44 dp |
| 13 | TalkBack | Descripciones en ✕, 🗑, ⌫, +, −, punto; pestañas, cuentas y categorías con estado seleccionado |
| 14 | Textos cortados | Puntos suspensivos; el monto se achica si es largo; pestañas en una línea |
| 15 | Teclado del cel encima del numérico al escribir la nota | El numérico se oculta mientras el teclado del cel está abierto |
| 16 | Un punto roto de MET tiraba todo | Cada punto se lee aparte; símbolo de 1, 6 o 12 h |
| 17 | Cuenta inexistente | Solo se guarda si la cuenta existe; aviso si no hay cuentas |
| 18 | `12..5` o `10.555` | El teclado no deja poner un segundo punto, más de 2 decimales ni dos signos seguidos (prueba `keypadKeys`) |
| 20 | La tarjeta brincaba al escribir | La línea de «queda» siempre reserva su espacio |
| 21 | «Todas» sin más categorías; no se podía quitar la categoría | Solo aparece si hay más; tocar la elegida la quita |
| 22 | Formatos según el idioma del sistema | `Locale.US` |
| 23 | `wmo` sin normalizar; «es el origen» poco legible | Minúsculas y sin espacios; solo se atenúa el icono |

## Qué no se hizo

- 19 (zona horaria de la ubicación en MET): se usa la del cel, que es donde estás.
- Guardar en segundo plano (11) y conservar lo escrito al girar (22): la escritura es de un solo registro y la app no gira.
