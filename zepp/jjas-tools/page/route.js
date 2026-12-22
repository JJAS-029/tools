// The route: time and «Empezar viaje» first (charges $5), then the legs in their line color
// (information, not buttons), reverse it or save it as a favorite.
import { replace } from '@zos/router'
import { makeScreen, C, toast, buzz } from '../utils/ui'
import { store } from '../utils/store'
import { findRoute, line, money, canPay, plural, FARES } from '../utils/metro'
import { startTrip } from '../utils/trip'

Page({
  build() {
    this.s = makeScreen()
    this.draw()
  },
  onResume() { if (this.s) this.draw() },
  draw() {
    const s = this.s
    s.clear()
    const { from, to } = store.sel()
    const r = from && to ? findRoute(from, to) : null
    if (!r) { s.title('Ruta'); s.info('Elige origen y destino distintos', ''); s.end(); return }
    s.title(`${r.from} → ${r.to}`)
    s.info(`≈ ${r.minutes} min`, plural(r.stops, 'estación', 'estaciones') + (r.transfers ? ` · ${plural(r.transfers, 'transbordo', 'transbordos')}` : ''))
    const bal = store.card().cents
    const sub = bal < 0 ? 'Avisa al bajar' : !canPay(bal) ? `Saldo insuficiente (${money(bal)}): no se cobra`
      : `Cobra ${money(FARES.metro.cents)} · quedan ${money(bal - FARES.metro.cents)}`
    s.card('Empezar viaje', sub, { bg: C.primary, fg: C.onPrimary, subFg: C.onPrimary, onClick: () => {
      const res = startTrip(r)
      buzz()
      if (res === 'low') toast('Te alcanza para menos de 2 viajes: recarga')
      if (res === 'short') toast('Saldo insuficiente: recarga tu tarjeta')
      if (res === 'again') toast('Ya estaba en curso: no se cobró otra vez')
      replace({ url: 'page/trip' })
    } })
    r.legs.forEach((leg, i) => {
      const l = line(leg.line)
      if (i > 0) s.note(`Transbordo en ${leg.from} → ${l.name}`)
      s.stripe(l.color, `${l.name} dir. ${leg.toward}`, `${plural(leg.stops, 'estación', 'estaciones')} · hasta ${leg.to}`)
    })
    s.card('⇄ Invertir', `${r.to} → ${r.from}`, { bg: C.variant, onClick: () => {
      buzz(); store.setSel({ from: r.to, to: r.from }); this.draw()
    } })
    const favs = store.favs()
    if (favs.some(([a, b]) => a === r.from && b === r.to)) {
      s.note('★ Guardado en favoritos')
    } else {
      s.card('☆ Guardar favorito', favs.length >= 3 ? 'Reemplaza al más viejo' : null, { bg: C.variant, onClick: () => {
        store.setFavs([...favs, [r.from, r.to]])
        buzz(); toast('Favorito guardado'); this.draw()
      } })
    }
    s.end()
  },
})
