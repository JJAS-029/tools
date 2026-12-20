import { BasePage } from '@zeppos/zml/base-page'
import { getDeviceInfo } from '@zos/device'
import ui from '@zos/ui'

// Connection test: can the phone-side service reach the PC on the home network, and an app
// on the same phone? (that's how the Metro balance and Koala y agentes would reach the watch).
const PC = 'http://192.168.1.7:4747/api/state' // the PC's current IP (later: set in the Zepp settings page)
const PHONE = 'http://127.0.0.1:4790/saldo' // our Android app serves the Tarjeta MI balance here (30 min after reading it)

Page(BasePage({
  build() {
    const { width, height } = getDeviceInfo()
    const text = (y, h, size, color, t) => ui.createWidget(ui.widget.TEXT, {
      x: Math.round(width * 0.08), y: Math.round(height * y), w: Math.round(width * 0.84), h: Math.round(height * h),
      text: t, color, text_size: size, align_h: ui.align.CENTER_H, align_v: ui.align.CENTER_V, text_style: ui.text_style.WRAP,
    })
    text(0.04, 0.1, 30, 0xffffff, 'Prueba de conexión')
    this.status = text(0.63, 0.34, 24, 0xb9cbd4, 'Toca un botón')
    const button = (y, label, url) => ui.createWidget(ui.widget.BUTTON, {
      x: Math.round(width * 0.1), y: Math.round(height * y), w: Math.round(width * 0.8), h: Math.round(height * 0.14),
      radius: Math.round(height * 0.07), text: label, text_size: 26, color: 0x112820,
      normal_color: 0x7ae4bb, press_color: 0x52c299, click_func: () => this.probe(label, url),
    })
    button(0.15, 'Eco (solo Bluetooth)', null)
    button(0.31, 'PC (red de casa)', PC)
    button(0.47, 'Este teléfono', PHONE)
  },
  probe(label, url) {
    const t0 = Date.now()
    let done = false
    const show = (msg) => { done = true; this.status.setProperty(ui.prop.TEXT, msg + ` (${((Date.now() - t0) / 1000).toFixed(1)} s)`) }
    this.status.setProperty(ui.prop.TEXT, label + ': probando…')
    // Never stuck: after 12 s say it got no answer at all.
    setTimeout(() => { if (!done) show(label + ': sin respuesta del teléfono') }, 12000)
    if (!url) {
      this.request({ method: 'eco' })
        .then((r) => show('Eco: el teléfono respondió ✓'))
        .catch((e) => show('Eco: falló ' + ((e && e.message) || e)))
      return
    }
    this.httpRequest({ method: 'get', url, timeout: 8000 })
      .then((r) => show(`${label}: respondió ${r.status}\n${String(typeof r.body === 'string' ? r.body : JSON.stringify(r.body)).slice(0, 50)}`))
      .catch((e) => show(`${label}: falló\n${(e && e.message) || JSON.stringify(e)}`))
  },
}))
