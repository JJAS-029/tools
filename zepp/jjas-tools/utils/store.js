// Saved state on the watch (LocalStorage, JSON): Metro selection, favorites, trip and Tarjeta MI.
import { LocalStorage } from '@zos/storage'
import { newBike } from './bike'

const ls = new LocalStorage()

function get(key, fallback) {
  try {
    const v = ls.getItem(key)
    return v === undefined || v === null || v === '' ? fallback : JSON.parse(v)
  } catch (e) {
    return fallback
  }
}
const put = (key, value) => ls.setItem(key, JSON.stringify(value))

export const store = {
  /** La llave que dio el teléfono al vincular (Ajustes → Reloj en Al Día). */
  phoneKey: () => get('phoneKey', ''),
  /** Gastos hoy: la cuenta que usaste la última vez y lo último que dijo el teléfono (para mostrar algo sin señal). */
  spendAcc: () => get('spendAcc', ''),
  setSpendAcc: (id) => put('spendAcc', id),
  spendLast: () => get('spendLast', null),
  setSpendLast: (v) => put('spendLast', v),
  setPhoneKey: (k) => put('phoneKey', k),
  /** Origin/destination being chosen. */
  sel: () => get('sel', { from: null, to: null }),
  setSel: (s) => put('sel', s),
  /** Up to 3 favorite routes [[from, to], …]. */
  favs: () => get('favs', []),
  setFavs: (f) => put('favs', f.slice(-3)),
  last: () => get('last', null),
  setLast: (l) => put('last', l),
  /** Tarjeta MI: cents (-1 unknown), when it was read from the card (0 = typed), last charge (for undo). */
  card: () => get('card', { cents: -1, ts: 0, lastCharge: 0 }),
  setCard: (c) => put('card', c),
  /** Trip in progress: { from, to, pos, alarm } or null. */
  trip: () => get('trip', null),
  setTrip: (t) => put('trip', t),
  /** Gym: the week from the PC { at, plan, ciclo, semana }, the session in progress, the rest timer
   *  { until, alarm } and finished sessions still to copy into KeepStrong (max 5). */
  /** Cargas del reloj (utils/charge.js; también la escribe el servicio de fondo). */
  charge: () => get('charge', null),
  ridesFix: () => get('ridesFix', 0),
  setRidesFix: (v) => put('ridesFix', v),
  phoneBat: () => get('phoneBat', null),
  setPhoneBat: (v) => put('phoneBat', v),
  nightAlarm: () => get('nightAlarm', 0),
  setNightAlarm: (id) => put('nightAlarm', id),
  bikeSent: () => get('bikeSent', ''),
  setBikeSent: (v) => put('bikeSent', v),
  placesDirty: () => get('placesDirty', false),
  setPlacesDirty: (v) => put('placesDirty', v),
  setCharge: (c) => put('charge', c),
  /** Lugares: [{id, name, lat?, lon?, ts?}]. */
  places: () => get('places', null),
  setPlaces: (l) => put('places', l),
  gymWeek: () => get('gymWeek', null),
  setGymWeek: (w) => put('gymWeek', w),
  gymSes: () => get('gymSes', null),
  setGymSes: (s) => put('gymSes', s),
  gymRest: () => get('gymRest', null),
  setGymRest: (r) => put('gymRest', r),
  gymCopy: () => get('gymCopy', []),
  setGymCopy: (l) => put('gymCopy', l.slice(-20)), // only pending ones stay (copied and sent leave), 20 is a safety cap
  /** Pila de la bici eléctrica (utils/bike.js). */
  bike: () => Object.assign(newBike(), get('bike', {})),
  setBike: (b) => put('bike', b),
  /** Orden del menú: ids de utils/tools.js. */
  menu: () => get('menu', null),
  setMenu: (ids) => put('menu', ids),
}
