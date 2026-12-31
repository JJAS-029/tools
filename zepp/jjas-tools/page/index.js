// Menú de JJAS Tools, en el orden que elijas («Ordenar»: tocar sube un lugar).
import { BasePage } from '@zeppos/zml/base-page'
import { push } from '@zos/router'
import { getDeviceInfo } from '@zos/device'
import { Battery } from '@zos/sensor'
import { BUILD } from '../utils/build'
import { makeScreen, C, buzz } from '../utils/ui'
import { store } from '../utils/store'
import { phoneRequest } from '../utils/phone'
import { ordered, move } from '../utils/tools'
import { ensureService, batteryLines } from '../utils/battery'

Page(BasePage({
  build() {
    this.s = makeScreen()
    this.sorting = false
    this.draw()
    ensureService() // anota las cargas del reloj en segundo plano
    this.fetchPhone()
  },
  onResume() { if (this.s && !this.sorting) { this.draw(); this.fetchPhone() } },
  onDestroy() { this.dead = true },

  /** La pila del teléfono (app JJAS Tools); se queda la última que llegó, con su hora. */
  fetchPhone() {
    if (this.asking) return
    // Al regresar de otra pantalla no hace falta preguntar otra vez enseguida (auditoría 2026-12-30)
    const old = store.phoneBat()
    if (old && Date.now() - old.ts < 120000) return
    this.asking = true
    // De paso le dice al cel la pila del reloj (para el resumen de la mañana y la noche)
    let w = ''
    try { w = '?reloj=' + new Battery().getCurrent() } catch (e) {}
    phoneRequest(this, { method: 'get', url: 'http://127.0.0.1:4790/pila' + w, timeout: 6000 })
      .then((r) => {
        const b = typeof r.body === 'string' ? JSON.parse(r.body) : r.body
        if (!b || !b.ok) return
        const v = { lv: b.lv, charging: !!b.charging, fullMin: b.fullMin, ts: Date.now() }
        const old = store.phoneBat()
        store.setPhoneBat(v)
        if (!this.dead && !this.sorting && (!old || old.lv !== v.lv || old.charging !== v.charging || Date.now() - old.ts > 600000)) this.draw()
      })
      .catch(() => {})
      .then(() => { this.asking = false })
  },

  draw() {
    const s = this.s
    s.clear()
    const tools = ordered(store.menu())
    if (this.sorting) {
      s.title('Ordenar')
      s.note('Toca una para subirla un lugar')
      tools.forEach((t, i) => {
        s.card(`${i + 1}. ${t.name}`, null, {
          bg: i === 0 ? C.primary : C.tonal, fg: i === 0 ? C.onPrimary : C.text,
          onClick: () => { buzz(); store.setMenu(move(store.menu(), t.id, -1)); this.draw() },
        })
      })
      s.card('Listo', null, { bg: C.primary, fg: C.onPrimary, onClick: () => { buzz(); this.sorting = false; this.draw() } })
      s.end()
      return
    }
    s.title('JJAS Tools')
    // La pila del reloj: cuándo lo cargaste y cuánto duró
    const bat = batteryLines()
    if (bat) s.stripe(bat.lv <= 15 ? C.error : bat.lv <= 30 ? C.warn : 0x6dd58c, bat.big, bat.small)
    const ph = store.phoneBat()
    if (ph) {
      const mins = Math.floor((Date.now() - ph.ts) / 60000)
      const big = `Cel ${ph.lv} %` + (ph.charging ? ' · cargando' : '')
      const small = [ph.charging && ph.fullMin > 0 ? `Lleno en ~${ph.fullMin >= 60 ? Math.floor(ph.fullMin / 60) + ' h ' : ''}${ph.fullMin % 60} min` : '',
        mins >= 2 ? `Visto hace ${mins < 60 ? mins + ' min' : Math.floor(mins / 60) + ' h'}` : ''].filter(Boolean).join('\n')
      s.stripe(ph.lv <= 15 ? C.error : ph.lv <= 30 ? C.warn : 0x6dd58c, big, small)
    }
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
}))
