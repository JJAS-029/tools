# JJAS Tools

Apps propias con estilo **Material 3 Expressive** para el **Galaxy Watch Ultra 2** (Wear OS) y su app compañera para **Android** (Galaxy S23).

> El reloj anterior era un **Huawei Watch Fit 3**: esa versión quedó en [`legacy/huawei-watch/`](legacy/huawei-watch/) (etiqueta `huawei-fit3-final`).

## Arquitectura

```
[phone/wear  app Wear OS]  <--Data Layer / Wi-Fi-->  [phone/app  app Android]
        │                                                  
        └──── red de la casa ────>  [monitor_cel  servidor de la PC :4747]
                                     agentes (Claude, Antigravity), cuotas, commits
```

| Carpeta | Qué contiene |
|---|---|
| `phone/wear/` | App del reloj: Kotlin + Compose for Wear OS (Material 3), Health Services, GPS |
| `phone/app/` | App del teléfono (Kotlin + Jetpack Compose M3 Expressive + CameraX) |
| `legacy/huawei-watch/` | App del Fit 3 (DevEco, JS lite wearable) y sus scripts |
| `docs/plan-wear-os.md` | **Plan vigente** |
| `docs/roadmap.md` | Plan histórico del Fit 3 |

## En el Galaxy Watch (`phone/wear/`)
- **🔋 Baterías:** bici (autonomía, viajes, editor de km) y reloj, con anillo ondulado.
- **📍 Lugares:** GPS, brújula con flecha animada y «Cómo llegar» en Maps.
- **🐨 Koala espejo:** se alimenta de tus pasos, tu sueño y la bici (Health Services); con la PC, también de tus commits y tus agentes.
- **🤖 Agentes:** quién trabaja en la PC, cuotas de Claude y avisos que vibran.

Compilar: `cd phone && ./gradlew :wear:testDebugUnitTest :wear:assembleDebug --no-configuration-cache`

## Versión Huawei Watch Fit 3 (legacy)

### En el reloj (`legacy/huawei-watch/`)
- **☀️ Now Brief:** resumen del día con saludo, clima + alertas inteligentes (lluvia/viento/calor/frío), efemérides de México, pila de la bici, jornada, Tarjeta MI y dólar.
- **🎵 Música y Playlists:** control multimedia con color dinámico M3 por canción, portada animada, **barra de avance sinusoidal** y volumen con la corona.
- **📸 Cámara (Foto y Video):** obturador remoto con temporizador (`0/3/10 s`), voltear cámara y grabación de video con cronómetro.
- **🔋 Baterías (Bici y Reloj):** autonomía estimada real con **anillos ondulados M3 Expressive**.
- **💰 Mi jornada:** anillo ondulado de turno, dinero ganado en vivo (editable por hora o desde nómina quincenal) y cronómetro de costo de junta.
- **🚇 Metro CDMX + 💳 Tarjeta MI:** 12 líneas, 195 estaciones sin internet, transbordos, aviso 1 estación antes de bajar y saldo de Tarjeta MI.
- **⚖️ Convertidor de unidades:** `USD ↔ MXN` (sincronizado vía puente), `lb ↔ kg`, `°F ↔ °C`, `mi ↔ km`, `oz ↔ g`, `ft ↔ m` con la corona.
- **📍 Lugares GPS + 🔬 Prueba de sensores:** tags con distancia/flecha (Bici, Carro, Casa Koala, Trabajo, Parquímetro) y diagnóstico de GPS, brújula, pulso, pasos y acelerómetro.
- **🐨 Koala Científico:** tamagotchi pixel art (portado de `koala_monitor`) conectado a tus pasos y viajes en bici.
- **🔧 Bici Kit:** checklist antes de salir, mantenimiento por km y **direccionales nocturnas** parpadeantes.
- **🍅 Pomodoro / HIIT, 💧 Hábitos, 🔢 Contador, 🧾 Propinas, 🎲 Para decidir, 💸 QR nativo, 🚗 Hoy No Circula, 🃏 Anki EN y 📳 Hora táctil en vibraciones.**

### En el teléfono (`phone/`)
- **Control multimedia y Spotify** (OAuth PKCE, playlists y reproducción).
- **Cámara Foto + Video** (CameraX `ImageCapture` + `VideoCapture`, funciona sobre pantalla de bloqueo).
- **🚴 Seguridad y bici (Fase 2):** aviso de ubicación por SMS cada hora ("Salí en bici" / "Ya llegué"), respuesta automática a "¿Dónde estás?" solo al contacto autorizado, y alerta "¿Llevas todo?" al salir del Wi-Fi.
- **Puentes de datos:** dólar diario (Frankfurter / open.er-api) y clima CDMX (Open-Meteo), ambos gratuitos sin API key.

Plan histórico: [docs/roadmap.md](docs/roadmap.md)
