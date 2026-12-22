import test from 'node:test'
import assert from 'node:assert/strict'
import { newBike, bikeState, bikeAddTrip, bikeAddKm, bikeUndo, bikeCharge, bikeNeedsCharge, fmtWhen, DAY, MAX_TRIPS } from '../utils/bike.js'

const T0 = new Date(2026, 11, 21, 8, 0).getTime()

test('viajes, restante y viajes que quedan', () => {
  let b = newBike()
  b = bikeAddTrip(b, 0, T0) // 6.0
  b = bikeAddTrip(b, 1, T0 + 9 * 3600000) // 6.4
  const s = bikeState(b, T0 + DAY)
  assert.equal(s.used, 12.4)
  assert.equal(s.remaining, 37.6)
  assert.equal(s.pct, 75)
  assert.equal(s.daily, 12.4)
  assert.deepEqual(s.left, [6, 5, 6, 12])
  assert.equal(b.chargeTs, T0) // el primer viaje supone que salió llena
})

test('deshacer, viajes cortos y tope de viajes', () => {
  let b = bikeAddKm(newBike(), 0.1, T0)
  assert.equal(b.trips.length, 0)
  b = bikeAddTrip(b, 3, T0)
  b = bikeUndo(b)
  assert.equal(b.trips.length, 0)
  assert.equal(b.odoKm, 0)
  for (let i = 0; i < MAX_TRIPS + 2; i++) b = bikeAddKm(b, 1, T0 + i)
  assert.equal(b.trips.length, MAX_TRIPS)
  assert.equal(bikeState(b, T0).used, 12)
})

test('carga: aprende el promedio y avisa al 25 %', () => {
  let b = newBike()
  b = bikeAddKm(b, 20, T0)
  b = bikeCharge(b, T0 + 2 * DAY)
  assert.equal(b.avgDaily, 10)
  assert.equal(b.trips.length, 0)
  let before = bikeAddKm(b, 36, T0 + 2 * DAY)
  let after = bikeAddKm(before, 3, T0 + 2 * DAY)
  assert.equal(bikeNeedsCharge(before, after, T0 + 2 * DAY), true)
  assert.equal(bikeNeedsCharge(after, bikeAddKm(after, 1, T0), T0 + 2 * DAY), false)
})

test('cuándo se acaba', () => {
  assert.equal(fmtWhen(T0 + 3600000, T0), 'hoy 09:00')
  assert.equal(fmtWhen(T0 + DAY, T0), 'mañana 08:00')
  assert.equal(fmtWhen(T0 + 3 * DAY, T0), 'jue 08:00')
  assert.equal(fmtWhen(T0 + 10 * DAY, T0), 'en 10 días')
})
