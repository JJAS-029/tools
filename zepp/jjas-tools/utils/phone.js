// El reloj le cuenta al teléfono (app JJAS Tools, 127.0.0.1:4790) lo que guarda aquí: tus lugares
// (para verlos en un mapa) y la pila de la bici (para avisarte de cargarla tras una rodada).
// Sin respuesta no pasa nada: se manda otra vez la próxima vez que cambie.
import { store } from './store'
import { bikeState } from './bike'

const BASE = 'http://127.0.0.1:4790'

/** JSON solo con ASCII (á → \u00e1): así los bytes y las letras coinciden al leerlo en el teléfono. */
const ascii = (o) => JSON.stringify(o).replace(/[\u007f-\uffff]/g, (c) => '\\u' + ('0000' + c.charCodeAt(0).toString(16)).slice(-4))

function post(page, path, data) {
  if (!page || !page.httpRequest) return Promise.resolve(false)
  return page.httpRequest({ method: 'post', url: BASE + path, body: ascii(data), headers: { 'Content-Type': 'application/json' }, timeout: 8000 })
    .then((r) => { const b = typeof r.body === 'string' ? JSON.parse(r.body) : r.body; return !!(b && b.ok) })
    .catch(() => false)
}

/** Lugares: si no llega (teléfono sin la app), queda pendiente y se reintenta al abrir Lugares o Bici. */
export function sendPlaces(page) {
  store.setPlacesDirty(true)
  return post(page, '/lugares', { places: store.places() || [] }).then((ok) => { if (ok) store.setPlacesDirty(false) })
}

export const retryPlaces = (page) => (store.placesDirty() ? sendPlaces(page) : null)

/** Pila de la bici: solo si cambió desde el último envío que sí llegó. */
export function sendBike(page) {
  const b = store.bike()
  const st = bikeState(b, Date.now())
  const data = { rangeKm: b.rangeKm, chargeTs: b.chargeTs, importFrom: b.importFrom || 0, usedKm: st.used, seen: b.seen || [] }
  const key = JSON.stringify(data)
  if (key === store.bikeSent()) return
  post(page, '/bici', Object.assign({ ts: Date.now() }, data)).then((ok) => { if (ok) store.setBikeSent(key) })
}
