// During the trip: next station, line and direction, a big «Llegué a la siguiente».
// Opened by the alarm with params 'alerta': vibrates «bajas en la siguiente».
import { back } from '@zos/router'
import { makeScreen, C, toast, buzz, bigBuzz } from '../utils/ui'
import { store } from '../utils/store'
import { line, stopsOf, legAt } from '../utils/metro'
import { currentRoute, advance, stepBack, finishTrip } from '../utils/trip'

Page({
  onInit(params) { this.alert = params === 'alerta' },
  build() {
    this.s = makeScreen()
    this.draw()
    if (this.alert) {
      bigBuzz()
      const r = currentRoute()
      if (r) toast(`Bajas en la siguiente: ${r.to}`)
    }
  },
  onResume() { if (this.s) this.draw() },
  draw() {
    const s = this.s
    s.clear()
    const t = store.trip()
    const r = currentRoute()
    if (!t || !r) { s.title('Viaje'); s.info('Sin viaje en curso', 'Elige una ruta'); s.end(); return }
    const stops = stopsOf(r)
    const next = stops[t.pos]
    const left = stops.length - t.pos
    s.title(`A ${r.to}`)
    if (!next) {
      s.info('¡Llegaste!', r.to, C.primary)
      s.card('Terminar', null, { bg: C.primary, fg: C.onPrimary, onClick: () => { finishTrip(); back() } })
      s.end()
      return
    }
    const leg = legAt(r, t.pos)
    const l = line(leg.line)
    // The last stretch stays on screen (a toast goes away while you look at the doors)
    if (left === 1) s.info('¡Bajas en la siguiente!', next.station, C.warn)
    else s.info(`Faltan ${left}`, `${t.pos} de ${stops.length} estaciones`)
    s.stripe(l.color, `Siguiente: ${next.station}`, `${l.name} · dir. ${leg.toward}` + (next.transferHere ? ' · transbordo aquí' : ''))
    s.card('Llegué a la siguiente', left === 1 ? 'Es tu estación' : `Toca al llegar a ${next.station}`,
      { bg: C.primary, fg: C.onPrimary, subFg: C.onPrimary, onClick: () => this.arrived(r, stops) })
    if (t.pos > 0) s.card('Me equivoqué: una atrás', `Vuelve a ${stops[t.pos - 1].station}`, { bg: C.variant,
      onClick: () => { stepBack(); buzz(); this.draw() } })
    s.card('Terminar viaje', 'Mantén presionado', { bg: C.variant, onLong: () => { finishTrip(); back() } })
    s.note('Aviso al bajar: vibra una estación antes, al tocar o por tiempo')
    s.end()
  },
  arrived(r, stops) {
    const reached = advance()
    if (!reached) return
    const pos = store.trip().pos
    const left = stops.length - pos
    // The transfer first: «bajas en la siguiente» must never hide «cambia de línea».
    let change = null
    if (reached.transferHere) { const lg = legAt(r, pos); change = `Cambia a la ${line(lg.line).name} dir. ${lg.toward}` }
    if (left === 0) { bigBuzz(); toast(`Llegaste a ${reached.station}`) }
    else if (left === 1) { bigBuzz(); toast([change, `Bajas en la siguiente: ${r.to}`].filter(Boolean).join(' · ')) }
    else if (change) { bigBuzz(); toast(change) }
    else buzz()
    this.draw()
  },
})
