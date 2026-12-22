// Pick a station: first the line (in its color), then the station. params = 'from' | 'to'.
import { back } from '@zos/router'
import { makeScreen, C, buzz } from '../utils/ui'
import { store } from '../utils/store'
import { LINES, line, onColor } from '../utils/metro'

Page({
  onInit(params) { this.slot = params === 'to' ? 'to' : 'from' },
  build() {
    this.s = makeScreen()
    this.lines()
  },
  lines() {
    const s = this.s
    s.clear()
    s.title(this.slot === 'from' ? 'Origen: línea' : 'Destino: línea')
    LINES.forEach((l) => {
      const fg = onColor(l.color)
      s.card(l.name, `${l.s[0]} – ${l.s[l.s.length - 1]}`, { bg: l.color, fg, subFg: fg, onClick: () => this.stations(l.id) })
    })
    s.end()
  },
  stations(id) {
    const s = this.s
    const l = line(id)
    s.clear()
    s.title(l.name)
    s.card('‹ Otra línea', null, { bg: C.variant, onClick: () => this.lines() })
    l.s.forEach((st) => {
      s.card(st, null, {
        bg: C.tonal,
        fg: l.color, // the station names in the line's color, on dark
        onClick: () => {
          const sel = store.sel()
          sel[this.slot] = st
          store.setSel(sel)
          buzz()
          back()
        },
      })
    })
    s.end()
  },
})
