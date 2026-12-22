// JJAS Tools menu: Metro CDMX, Koala y agentes, Gym, Bici.
import { push } from '@zos/router'
import { getDeviceInfo } from '@zos/device'
import { BUILD } from '../utils/build'
import { makeScreen, C } from '../utils/ui'

Page({
  build() {
    const s = makeScreen()
    s.title('JJAS Tools')
    s.card('Metro CDMX', 'Rutas, viaje con aviso al bajar y Tarjeta MI', { bg: C.primary, fg: C.onPrimary, subFg: C.onPrimary,
      onClick: () => push({ url: 'page/metro' }) })
    s.card('Koala y agentes', 'Tu Koala, Claude y Gemini; aprueba permisos', { onClick: () => push({ url: 'page/koala' }) })
    s.card('Gym', 'Rutina de KeepStrong, series y descansos', { onClick: () => push({ url: 'page/gym' }) })
    s.card('Bici', 'Pila de la bici eléctrica y viajes que te quedan', { onClick: () => push({ url: 'page/bike' }) })
    const d = getDeviceInfo()
    s.note(`Versión ${BUILD} · pantalla ${d.width}×${d.height}`)
    s.end()
  },
})
