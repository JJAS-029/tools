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
