// Bici: la pila de la bici eléctrica. Toca una ruta al terminar el viaje; la pila se descuenta en km,
// dice cuántos viajes te quedan de cada ruta y cuándo se acaba según lo que ruedas al día.
// «Cargué al 100 %» se mantiene presionado (borra los viajes de la carga).
// Las rodadas que el Bip Max graba llegan solas: Zepp las pasa a Health Connect y la app JJAS Tools
// del teléfono las sirve en 127.0.0.1:4790/rodadas; aquí se suman con sus km reales.
import { BasePage } from '@zeppos/zml/base-page'
import { makeScreen, C, toast, buzz, bigBuzz } from '../utils/ui'
import { store } from '../utils/store'
import { bikeState, bikeAddTrip, bikeUndo, bikeCharge, bikeNeedsCharge, importRides, fmtWhen, fmtAgo, km, CHARGE_WARN_PCT } from '../utils/bike'

const SYNC = {
  buscando: 'Buscando rodadas en el teléfono…',
  ok: 'Rodadas del reloj al día (se suman solas)',
  sin_app: 'Abre JJAS Tools en el teléfono para traer tus rodadas',
  sin_permiso: 'Falta el permiso de Health Connect en JJAS Tools del teléfono',
}

const PHONE_RIDES = 'http://127.0.0.1:4790/rodadas'

const GREEN = 0x6dd58c
const color = (pct) => (pct <= 10 ? C.error : pct <= CHARGE_WARN_PCT ? C.warn : GREEN)

Page(BasePage({
  build() {
    this.s = makeScreen()
    this.sync = 'buscando'
    this.draw()
    this.fetchRides()
  },
  onResume() { if (this.s) this.draw() },
  onDestroy() { if (this.rangeTimer) clearTimeout(this.rangeTimer) },

  /** Pide al teléfono las rodadas (lee Health Connect en ese momento) y suma las nuevas. */
  fetchRides() {
    this.sync = 'buscando'
    this.httpRequest({ method: 'get', url: PHONE_RIDES, timeout: 15000 })
      .then((r) => {
        const body = typeof r.body === 'string' ? JSON.parse(r.body) : r.body
        if (r.status !== 200 || !body || !body.ok) { this.sync = 'sin_app'; return }
        if (!body.access) { this.sync = 'sin_permiso'; return }
        const cur = store.bike()
        const res = importRides(cur, body.rides || [], Date.now())
        if (JSON.stringify(res.bike) !== JSON.stringify(cur)) store.setBike(res.bike) // no write when nothing changed
        this.sync = 'ok'
        this.syncAt = Date.now()
        if (res.added.length) {
          if (res.warn) bigBuzz(); else buzz()
          toast(res.added.length === 1 ? `Rodada sumada: ${km(res.added[0])} km` : `${res.added.length} rodadas sumadas: ${res.added.map(km).join(' + ')} km`)
        }
      })
      .catch(() => { this.sync = 'sin_app' })
      .then(() => this.draw())
  },

  save(b) { store.setBike(b); this.draw() },

  trip(i) {
    const now = Date.now()
    const before = store.bike()
    const after = bikeAddTrip(before, i, now)
    if (bikeNeedsCharge(before, after, now)) { bigBuzz(); toast('Carga la bici') } else buzz()
    this.save(after)
  },

  draw() {
    const s = this.s
    const b = store.bike()
    const now = Date.now()
    const st = bikeState(b, now)
    s.clear()
    s.title('Bici')
    if (this.sync === 'sin_app' || this.sync === 'sin_permiso') s.note(SYNC[this.sync]) // first thing: the rides aren't arriving
    if (!st.charged) {
      s.info(`${b.rangeKm} km`, 'Pila llena: registra tu primer viaje')
    } else {
      s.stripe(color(st.pct), `${km(st.remaining)} km · ${st.pct} %`,
        st.etaTs ? `Se acaba ${fmtWhen(st.etaTs, now)} (≈${km(st.daily)} km al día)` : `${km(st.used)} km usados`)
      if (st.pct <= CHARGE_WARN_PCT) s.note('Toca cargarla')
    }

    b.uses.forEach((u, i) => {
      const left = st.left[i]
      s.card(u.n, `${km(u.km)} km · ${left === 1 ? 'te queda 1 viaje' : `te quedan ${left} viajes`}`, {
        bg: i === 0 ? C.primary : C.tonal, fg: i === 0 ? C.onPrimary : C.text, subFg: i === 0 ? C.onPrimary : left <= 1 ? C.warn : C.dim,
        onClick: () => this.trip(i),
      })
    })

    if (b.trips.length) {
      const last = b.trips[b.trips.length - 1]
      s.card('Deshacer último viaje', `${km(last.km)} km · ${fmtAgo(now - last.ts)}`, { bg: C.variant, onClick: () => { buzz(); this.save(bikeUndo(b)); toast('Viaje quitado') } })
    }
    s.card('Cargué al 100 %', 'Mantén presionado', { bg: C.variant, subFg: C.warn, onLong: () => { this.save(bikeCharge(store.bike(), Date.now())); toast('Pila llena') } })

    s.note(`Autonomía con la pila llena: ${b.rangeKm} km`)
    // − / + change the number at once; the km and trips above are redrawn a moment after the last tap
    const range = (d) => {
      const x = store.bike(); x.rangeKm = Math.min(200, Math.max(5, x.rangeKm + d)); store.setBike(x); setR(`${x.rangeKm} km`)
      if (this.rangeTimer) clearTimeout(this.rangeTimer)
      this.rangeTimer = setTimeout(() => { this.rangeTimer = null; this.draw() }, 1200)
    }
    const setR = s.stepper(`${b.rangeKm} km`, () => range(-5), () => range(5))
    if (st.charged) s.note(`Cargada ${fmtAgo(st.sinceMs)} · ${km(st.used)} km desde entonces`)
    if (b.odoKm > 0) s.note(`Total recorrido: ${km(b.odoKm)} km`)
    if (this.sync === 'buscando' || this.sync === 'ok') s.note(SYNC[this.sync])
    if (this.sync !== 'buscando') s.card('Buscar rodadas', null, { bg: C.variant, onClick: () => { buzz(); this.fetchRides(); this.draw() } })
    s.end()
  },
}))
