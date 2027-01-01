// El reloj le cuenta al teléfono (app Al Día, 127.0.0.1:4790) lo que guarda aquí: tus lugares
// (para verlos en un mapa) y la pila de la bici (para avisarte de cargarla tras una rodada).
// Sin respuesta no pasa nada: se manda otra vez la próxima vez que cambie.
import { store } from './store'
import { bikeState } from './bike'

const BASE = 'http://127.0.0.1:4790'

const body = (r) => (typeof r.body === 'string' ? JSON.parse(r.body) : r.body)

/**
 * Toda llamada al teléfono pasa por aquí: lleva la llave del reloj. Si el teléfono responde 401 (aún no
 * tenemos la llave o cambió), se pide en /vincular (solo funciona 2 min tras tocar «Vincular reloj») y se reintenta.
 */
export function phoneRequest(page, opts) {
  const go = () => page.httpRequest(Object.assign({}, opts, { headers: Object.assign({}, opts.headers || {}, { 'X-AlDia': store.phoneKey() }) }))
  return go().then((r) => {
    if (r.status !== 401) return r
    return page.httpRequest({ method: 'get', url: BASE + '/vincular', timeout: 5000 })
      .then((v) => { const b = body(v); if (v.status === 200 && b && b.key) { store.setPhoneKey(b.key); return go() } return r })
      .catch(() => r)
  })
}

/** JSON solo con ASCII (á → \u00e1): así los bytes y las letras coinciden al leerlo en el teléfono. */
const ascii = (o) => JSON.stringify(o).replace(/[\u007f-\uffff]/g, (c) => '\\u' + ('0000' + c.charCodeAt(0).toString(16)).slice(-4))

function post(page, path, data) {
  if (!page || !page.httpRequest) return Promise.resolve(false)
  return phoneRequest(page, { method: 'post', url: BASE + path, body: ascii(data), headers: { 'Content-Type': 'application/json' }, timeout: 8000 })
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
  const data = { rangeKm: b.rangeKm, chargeTs: b.chargeTs, importFrom: b.importFrom || 0, usedKm: st.used, seen: b.seen || [], editId: b.editId || 0 }
  const key = JSON.stringify(data)
  if (key === store.bikeSent()) return
  post(page, '/bici', Object.assign({ ts: Date.now() }, data)).then((ok) => { if (ok) store.setBikeSent(key) })
}
