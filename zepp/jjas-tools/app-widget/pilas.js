// Tarjeta de acceso rápido «Pilas» (desliza a la derecha desde la carátula): reloj, cel y bici
// de un vistazo. La tarjeta no puede hablar con el teléfono: el cel es el último que vio el menú.
// Tocarla abre JJAS Tools.
import { createWidget, widget, align, prop, getAppWidgetSize } from '@zos/ui'
import { Battery } from '@zos/sensor'
import { push } from '@zos/router'
import { store } from '../utils/store'
import { bikeState } from '../utils/bike'

const GREEN = 0x6dd58c
const color = (lv) => (lv <= 15 ? 0xffb4ab : lv <= 30 ? 0xffd27a : GREEN)

function ago(ms) {
  const m = Math.floor(ms / 60000)
  return m < 2 ? '' : m < 60 ? ` · hace ${m} min` : ` · hace ${Math.floor(m / 60)} h`
}

AppWidget({
  build() {
    try {
      const size = getAppWidgetSize() || {}
      const w = size.w || 400
      const m = 16
      // Toda la tarjeta abre la app (va primero: los textos quedan encima)
      createWidget(widget.BUTTON, { x: 0, y: 0, w, h: size.h || 200, text: '', normal_color: 0x000000, press_color: 0x1f1f1f, radius: size.radius || 0,
        click_func: () => { try { push({ url: 'page/index' }) } catch (e) { /* nada */ } } })
      this.watch = createWidget(widget.TEXT, { x: m, y: m, w: w - 2 * m, h: 50, text: '', text_size: 36, color: GREEN, align_h: align.LEFT })
      this.phone = createWidget(widget.TEXT, { x: m, y: m + 54, w: w - 2 * m, h: 44, text: '', text_size: 30, color: GREEN, align_h: align.LEFT })
      this.bike = createWidget(widget.TEXT, { x: m, y: m + 100, w: w - 2 * m, h: 40, text: '', text_size: 26, color: 0xc4c7c5, align_h: align.LEFT })
      this.update()
    } catch (e) { /* sin tarjeta */ }
  },
  onResume() { try { this.update() } catch (e) { /* nada */ } },

  update() {
    let lv = -1
    try { lv = new Battery().getCurrent() } catch (e) { /* sin sensor */ }
    if (lv >= 0) this.watch.setProperty(prop.MORE, { text: `Reloj ${lv} %`, color: color(lv) })
    const ph = store.phoneBat()
    if (ph) this.phone.setProperty(prop.MORE, { text: `Cel ${ph.lv} %${ph.charging ? ' · cargando' : ''}${ago(Date.now() - ph.ts)}`, color: color(ph.lv) })
    else this.phone.setProperty(prop.MORE, { text: 'Cel: abre JJAS Tools una vez', color: 0xc4c7c5 })
    const b = store.bike()
    if (b && b.chargeTs > 0) {
      const st = bikeState(b, Date.now())
      this.bike.setProperty(prop.MORE, { text: `Bici ${st.pct} % · ${st.remaining} km`, color: color(st.pct) })
    } else this.bike.setProperty(prop.MORE, { text: '', color: 0xc4c7c5 })
  },
})
