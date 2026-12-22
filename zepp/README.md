# JJAS Tools para Amazfit (Zepp OS)

App propia para el **Amazfit Bip Max** (Zepp OS 5, API 4.4, pantalla 432×514).
Partes: la app del reloj (`page/`), el servicio que corre dentro de la app Zepp del
teléfono (`app-side/`, hace las peticiones de red) y su comunicación por Bluetooth (ZML).

## Compilar e instalar
- Herramienta: `npm i -g @zeppos/zeus-cli` y `zeus login` (cuenta de desarrollador Zepp).
- **Compilar fuera de `Documents`:** dentro de esa carpeta `zeus` falla con «Source and
  destination must not be the same» (copia de archivos). Se copia el proyecto a una carpeta
  temporal y se compila ahí.
- **ZML 0.0.27:** la 0.0.50 no compila en el reloj al instalar («SyntaxError: invalid
  property name» en la parte del reloj).
- **Pantalla completa del Bip Max:** en `app.json`, `app._pikeCompatibled: 1` y `platforms: [{st: "s", sr: "w432", dw: 432}]`, nivel de API 4.4, e íconos en `assets/common.s` y `assets/common.w432-s`. Sin eso el reloj da a la app una ventana de 390×450 centrada, con marcos negros (docs de Zepp: «Screen adaptation», sección Bip Max).
- `zeus preview` genera un QR (válido 7 días) que se escanea con la app Zepp en modo
  desarrollador.

## Herramientas (2026-12-21)
- **Metro CDMX:** rutas sin red, viaje con «Llegué a la siguiente», «una atrás», aviso al bajar
  (alarma única), cobro automático. Saldo de la Tarjeta MI: la app Android lo lee por NFC y lo
  sirve en `http://127.0.0.1:4790/saldo` 30 min; el servicio de Zepp lo pide.
- **Koala y agentes:** el servicio de Zepp pide `GET /api/reloj` a monitor_cel (lectura compacta)
  cada 15 s mientras la pantalla está abierta, y responde permisos con `POST /api/permiso/responder`.
  La dirección de la PC y el token se guardan en la página de Ajustes de la app Zepp (teléfono);
  el token nunca llega al reloj.
- **Gym:** la rutina de hoy de KeepStrong llega de monitor_cel (`GET /api/gym/hoy`, que guarda en el
  reloj un ciclo completo para entrenar sin conexión). Series con peso en kg o lb y reps con − / +,
  «Hecha» arranca el descanso (una alarma vibra aunque la pantalla esté apagada), ejercicios en
  cualquier orden, deshacer y terminar (mantener). Al terminar queda en «Por copiar» con el resumen
  para pasarlo a mano a KeepStrong y se manda a la PC (`POST /api/gym/sesion` →
  `gym/stats/reloj_sesiones.json`). La llave de KeepStrong solo vive en la PC (`gym/.env`).
  Lógica en `utils/gym.js`, probada con `node --test test/`.

## Carátula «JJAS Expressive» (`caratula/`)

Material 3 Expressive con la hora y la fecha **a la derecha** (con manga o chamarra se ve esa mitad).
Cinco espacios editables (pasos, ritmo, calorías, batería, UV, humedad, distancia, clima) y cuatro
temas de color (Menta, Lavanda, Cielo, Durazno): mantener presionada la carátula → editar.

- `design/gen.py` genera todas las imágenes (`assets/`), las posiciones (`watchface/layout.js`) y las
  maquetas (`design/maqueta*.png`). Tipografía Google Sans Flex (OFL), descargada fuera del repo.
- Instalar: `python zepp/preview.py caratula`.
- **Bici:** la pila de la bici eléctrica (autonomía 50 km editable). Un toque en la ruta al terminar
  el viaje (ida 6.0, regreso 6.4, Casa Koala 6.0, mandados 3.0 km); muestra km y % restantes,
  viajes que quedan por ruta y cuándo se acaba; vibra fuerte al bajar a 25 %. Lógica en `utils/bike.js`
  (la misma de `BattCalc.kt` del Galaxy), probada con `node --test test/`.
  Las rodadas que graba el Bip Max llegan solas: Zepp las escribe en Health Connect y la app del
  teléfono las sirve en `http://127.0.0.1:4790/rodadas` (lee Health Connect al momento); el reloj
  suma cada una una sola vez y solo las que terminan después de activarlo.
