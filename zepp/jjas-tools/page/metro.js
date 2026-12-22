// Metro home: trip in progress, favorites, origin/destination, route, Tarjeta MI.
import { BasePage } from '@zeppos/zml/base-page'
import { push } from '@zos/router'
import { makeScreen, C, toast } from '../utils/ui'
import { store } from '../utils/store'
import { findRoute, stopsOf, money, tripsLeft, plural } from '../utils/metro'
import { refreshBalance, currentRoute } from '../utils/trip'

Page(BasePage({
  build() {
    this.s = makeScreen()
    this.draw()
    // The balance the phone read from the card (if it's newer than ours).
    refreshBalance(this).then((res) => { if (res === 'changed') { this.draw(); toast('Saldo de tu tarjeta actualizado') } })
  },
  onResume() { if (this.s) this.draw() },
  draw() {
    const s = this.s
    s.clear()
    s.title('Metro CDMX')
    const trip = store.trip()
    const r = currentRoute()
    if (trip && r) {
      const left = stopsOf(r).length - trip.pos
      s.card('Viaje en curso', `A ${r.to} · faltan ${left}`, { bg: C.primary, fg: C.onPrimary, subFg: C.onPrimary,
        onClick: () => push({ url: 'page/trip' }) })
    }
    const sel = store.sel()
    const favs = store.favs()
    const open = (a, b) => { store.setSel({ from: a, to: b }); push({ url: 'page/route' }) }
    favs.forEach(([a, b], i) => {
      const fr = findRoute(a, b)
      s.card(`★ ${a} → ${b}`, fr ? `≈ ${fr.minutes} min · ${plural(fr.stops, 'estación', 'estaciones')}` : '', {
        onClick: () => open(a, b),
        onLong: () => { store.setFavs(favs.filter((_, j) => j !== i)); toast('Favorito borrado'); this.draw() },
      })
    })
    const last = store.last()
    if (last && !favs.some(([a, b]) => a === last[0] && b === last[1])) {
      s.card(`Repetir: ${last[0]} → ${last[1]}`, null, { bg: C.variant, onClick: () => open(last[0], last[1]) })
    }
    s.card('Origen', sel.from || 'Elige estación', { onClick: () => push({ url: 'page/pick', params: 'from' }) })
    s.card('Destino', sel.to || 'Elige estación', { onClick: () => push({ url: 'page/pick', params: 'to' }) })
    if (sel.from && sel.to && sel.from !== sel.to) {
      s.card('Ver ruta', `${sel.from} → ${sel.to}`, { bg: C.primary, fg: C.onPrimary, subFg: C.onPrimary,
        onClick: () => push({ url: 'page/route' }) })
    }
    const c = store.card()
    s.card('Tarjeta MI', c.cents < 0 ? 'Acerca la tarjeta al teléfono' : `${money(c.cents)} · ${plural(tripsLeft(c.cents), 'viaje', 'viajes')} de Metro`,
      { bg: C.variant, onClick: () => push({ url: 'page/card' }) })
    if (favs.length) s.note('Consejo: mantén un favorito para borrarlo')
    s.end()
  },
}))
