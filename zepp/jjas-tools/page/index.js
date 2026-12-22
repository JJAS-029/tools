// JJAS Tools menu (more tools will hang from here: Koala y agentes, Gym).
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
    s.note('Pronto: Koala y agentes, Gym')
    const d = getDeviceInfo()
    s.note(`Versión ${BUILD} · pantalla ${d.width}×${d.height}`)
    s.end()
  },
})
