// Trip and Tarjeta MI actions (watch side): charges, the single «bajas en la siguiente» alarm,
// and the balance the phone app offers on 127.0.0.1:4790 (read from the card by NFC).
import { set as alarmSet, cancel as alarmCancel } from '@zos/alarm'
import { store } from './store'
import { phoneRequest } from './phone'
import { findRoute, stopsOf, alertMinutes, canPay, crossedLow, FARES } from './metro'

export const PHONE_BALANCE = 'http://127.0.0.1:4790/saldo'

/** Charges a fare if it's affordable. Returns 'ok', 'low' (just dropped below 2 trips), 'short' or 'unknown'. */
export function charge(fare) {
  const c = store.card()
  if (c.cents < 0) return 'unknown'
  if (!canPay(c.cents, fare)) return 'short'
  const after = c.cents - fare.cents
  store.setCard({ ...c, cents: after, lastCharge: fare.cents })
  return crossedLow(c.cents, after) ? 'low' : 'ok'
}

/** Undoes the last charge (lastCharge > 0) or the last recharge (lastCharge < 0). */
export function undoCharge() {
  const c = store.card()
  if (c.lastCharge && c.cents >= 0) store.setCard({ ...c, cents: Math.max(0, c.cents + c.lastCharge), lastCharge: 0 })
}

export function recharge(cents) {
  const c = store.card()
  const before = Math.max(0, c.cents)
  store.setCard({ ...c, cents: before + cents, lastCharge: -cents })
}

export function setManual(cents) { store.setCard({ cents, ts: 0, lastCharge: 0 }) }

/** The phone read the card: that balance wins (if it's newer than what we have). */
export function fromPhone(cents, ts) {
  const c = store.card()
  if (typeof cents !== 'number' || cents < 0 || ts <= c.ts) return false
  store.setCard({ cents, ts, lastCharge: 0 })
  return true
}

let lastAsk = 0

/**
 * Asks the phone app for the balance (page must be a ZML BasePage). Resolves 'changed' (a newer
 * reading), 'same' (the app answered, nothing new) or 'offline' (the app isn't running).
 * Automatic asks (force false) happen at most once every 30 s (Metro → Tarjeta MI right after).
 */
export function refreshBalance(page, force) {
  if (!force && Date.now() - lastAsk < 30000) return Promise.resolve('same')
  lastAsk = Date.now()
  return phoneRequest(page, { method: 'get', url: PHONE_BALANCE, timeout: 5000 })
    .then((r) => {
      const b = typeof r.body === 'string' ? JSON.parse(r.body) : r.body
      if (r.status !== 200 || !b) return 'offline'
      return b.ok && fromPhone(b.cents, b.ts) ? 'changed' : 'same'
    })
    .catch(() => 'offline')
}

// ---------- Trip ----------
export function currentRoute() {
  const t = store.trip()
  return t ? findRoute(t.from, t.to) : null
}

function schedule(t) {
  if (t.alarm) { try { alarmCancel(t.alarm) } catch (e) {} }
  t.alarm = 0
  const r = findRoute(t.from, t.to)
  const min = r ? alertMinutes(r, t.pos) : null
  // One alarm per trip: at the estimated arrival to the station before yours; opens the trip and vibrates.
  if (min != null) {
    try { t.alarm = alarmSet({ url: 'page/trip', delay: min * 60, param: 'alerta', store: true }) || 0 } catch (e) { t.alarm = 0 }
  }
  return t
}

/**
 * Starts the trip; charges the Metro (automatic, decided 2026-12-07). Returns the charge result.
 * The same trip already started and not moved yet (a second tap) isn't charged twice; another trip
 * in progress is replaced (its alarm cancelled).
 */
export function startTrip(r) {
  const t = store.trip()
  if (t && t.from === r.from && t.to === r.to && t.pos === 0) return 'again'
  if (t) finishTrip()
  const res = charge(FARES.metro)
  store.setLast([r.from, r.to])
  store.setTrip(schedule({ from: r.from, to: r.to, pos: 0, alarm: 0 }))
  return res
}

/** «Llegué a la siguiente»: returns the stop reached, or null. */
export function advance() {
  const t = store.trip()
  const r = currentRoute()
  if (!t || !r) return null
  const stops = stopsOf(r)
  if (t.pos >= stops.length) return null
  t.pos++
  store.setTrip(schedule(t))
  return stops[t.pos - 1]
}

/** One station back (a double tap in the car). */
export function stepBack() {
  const t = store.trip()
  if (!t || t.pos <= 0) return
  t.pos--
  store.setTrip(schedule(t))
}

export function finishTrip() {
  const t = store.trip()
  if (t && t.alarm) { try { alarmCancel(t.alarm) } catch (e) {} }
  store.setTrip(null)
}
