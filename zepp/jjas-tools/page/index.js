// Menú de JJAS Tools, en el orden que elijas («Ordenar»: tocar sube, mantener baja).
import { push } from '@zos/router'
import { getDeviceInfo } from '@zos/device'
import { BUILD } from '../utils/build'
import { makeScreen, C, buzz } from '../utils/ui'
import { store } from '../utils/store'
import { ordered, move } from '../utils/tools'

Page({
  build() {
    this.s = makeScreen()
    this.sorting = false
    this.draw()
  },

  draw() {
    const s = this.s
    s.clear()
    const tools = ordered(store.menu())
    if (this.sorting) {
      s.title('Ordenar')
      s.note('Toca para subir · mantén para bajar')
      tools.forEach((t, i) => {
        s.card(`${i + 1}. ${t.name}`, null, {
          bg: i === 0 ? C.primary : C.tonal, fg: i === 0 ? C.onPrimary : C.text,
          onClick: () => { buzz(); store.setMenu(move(store.menu(), t.id, -1)); this.draw() },
          onLong: () => { store.setMenu(move(store.menu(), t.id, 1)); this.draw() },
        })
      })
      s.card('Listo', null, { bg: C.primary, fg: C.onPrimary, onClick: () => { buzz(); this.sorting = false; this.draw() } })
      s.end()
      return
    }
    s.title('JJAS Tools')
    tools.forEach((t, i) => {
      const first = i === 0 // la primera, resaltada
      s.card(t.name, t.sub, {
        bg: first ? C.primary : C.tonal, fg: first ? C.onPrimary : C.text, subFg: first ? C.onPrimary : C.dim,
        onClick: () => push({ url: t.url }),
      })
    })
    s.card('Ordenar herramientas', null, { bg: C.variant, onClick: () => { buzz(); this.sorting = true; this.draw() } })
    const d = getDeviceInfo()
    s.note(`Versión ${BUILD} · pantalla ${d.width}×${d.height}`)
    s.end()
  },
})
