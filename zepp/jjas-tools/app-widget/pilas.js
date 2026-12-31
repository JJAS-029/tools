// Tarjeta de acceso rápido «Pilas» (desliza a la derecha desde la carátula): dos círculos, reloj y
// cel, con el porcentaje en medio. La tarjeta no puede hablar con el teléfono: el cel es el último
// que vio el menú. Tocar un porcentaje abre JJAS Tools. Máximo 5 elementos por tarjeta.
import { createWidget, widget, align, prop, event, getAppWidgetSize, setAppWidgetSize } from '@zos/ui'
import { Battery } from '@zos/sensor'
import { push } from '@zos/router'
import { store } from '../utils/store'

const H = 180 // chica: solo dos círculos
const color = (lv) => (lv <= 15 ? 0xffb4ab : lv <= 30 ? 0xffd27a : 0x6dd58c)

AppWidget({
  build() {
    try {
      try { setAppWidgetSize({ h: H }) } catch (e) { /* tamaño de fábrica */ }
      const size = getAppWidgetSize() || {}
      const w = size.w || 400
      const h = size.h || H
      const x0 = Math.round((w - 400) / 2)
      const cy = Math.round(h / 2)
      // Las dos pistas grises en una sola imagen (para no pasar de 5 elementos)
      createWidget(widget.IMG, { x: x0, y: cy - 80, w: 400, h: 160, src: 'rings.png' })
      const open = () => { try { push({ url: 'page/index' }) } catch (e) { /* nada */ } }
      const ring = (cx) => createWidget(widget.ARC_PROGRESS, {
        center_x: x0 + cx, center_y: cy, radius: 63, start_angle: -90, end_angle: 270,
        color: 0x6dd58c, line_width: 10, corner_flag: 0, level: 0,
      })
      const label = (cx) => {
        const t = createWidget(widget.TEXT, { x: x0 + cx - 58, y: cy - 36, w: 116, h: 72, text: '', text_size: 26, color: 0xe3e3e3, align_h: align.CENTER_H, align_v: align.CENTER_V })
        t.addEventListener(event.CLICK_UP, open)
        return t
      }
      this.watchArc = ring(100)
      this.phoneArc = ring(300)
      this.watchTxt = label(100)
      this.phoneTxt = label(300)
      this.update()
    } catch (e) { /* sin tarjeta */ }
  },
  onResume() { try { this.update() } catch (e) { /* nada */ } },

  update() {
    let lv = -1
    try { lv = new Battery().getCurrent() } catch (e) { /* sin sensor */ }
    if (lv >= 0) {
      this.watchArc.setProperty(prop.MORE, { level: lv, color: color(lv) })
      this.watchTxt.setProperty(prop.TEXT, `${lv}%\nReloj`)
    }
    const ph = store.phoneBat()
    if (ph) {
      const age = Date.now() - ph.ts
      const old = age > 30 * 60000 // dato viejo: el círculo en gris y sin «+» (ya no se sabe si sigue cargando)
      this.phoneArc.setProperty(prop.MORE, { level: ph.lv, color: old ? 0x8e918f : color(ph.lv) })
      this.phoneTxt.setProperty(prop.TEXT, age > 12 * 3600000 ? '--\nCel' : `${ph.lv}%\n${ph.charging && !old ? 'Cel +' : 'Cel'}`)
    } else this.phoneTxt.setProperty(prop.TEXT, '--\nCel')
  },
})
