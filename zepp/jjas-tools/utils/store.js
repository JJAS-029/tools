// Saved state on the watch (LocalStorage, JSON): Metro selection, favorites, trip and Tarjeta MI.
import { LocalStorage } from '@zos/storage'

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
}
