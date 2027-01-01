import test from 'node:test'
import assert from 'node:assert/strict'
import { newBike, bikeState, bikeAddTrip, bikeAddKm, bikeUndo, bikeCharge, bikeNeedsCharge, importRides, fmtWhen, DAY, MAX_TRIPS } from '../utils/bike.js'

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

test('rodadas de Zepp: una vez cada una y solo las nuevas', () => {
  const old = { id: 'a', end: T0 - 1000, km: 6.0 }
  let r = importRides(newBike(), [old], T0)
  assert.deepEqual(r.added, []) // antes de activar: ya se contó a mano
  assert.equal(r.bike.importFrom, T0)
  const rides = [old, { id: 'b', end: T0 + 1000, km: 6.26 }, { id: 'c', end: T0 + 2000, km: 0.1 }]
  r = importRides(r.bike, rides, T0 + 3000)
  assert.deepEqual(r.added, [6.3])
  assert.equal(bikeState(r.bike, T0 + 3000).used, 6.3)
  r = importRides(r.bike, rides, T0 + 4000)
  assert.deepEqual(r.added, []) // ya vistas
})

test('cuándo se acaba', () => {
  assert.equal(fmtWhen(T0 + 3600000, T0), 'hoy 09:00')
  assert.equal(fmtWhen(T0 + DAY, T0), 'mañana 08:00')
  assert.equal(fmtWhen(T0 + 3 * DAY, T0), 'jue 08:00')
  assert.equal(fmtWhen(T0 + 10 * DAY, T0), 'en 10 días')
})

test('una rodada real reemplaza el viaje tocado a mano (±30 min) y no cuenta lo de antes de cargar', () => {
  const t0 = Date.UTC(2026, 11, 21, 15, 0)
  let b = Object.assign(newBike(), { importFrom: t0 - DAY })
  b = bikeAddTrip(b, 0, t0) // 6.0 a mano
  const r = importRides(b, [{ id: 'a', start: t0 - 20 * 60000, end: t0 + 5 * 60000, km: 5.97 }], t0 + 6 * 60000)
  assert.equal(r.bike.trips.length, 1)
  assert.equal(r.bike.trips[0].km, 6)
  assert.equal(r.bike.totalTrips, 1)
  const charged = bikeCharge(r.bike, t0 + 3600000)
  const r2 = importRides(charged, [{ id: 'b', start: t0 + 1000, end: t0 + 1800000, km: 3 }], t0 + 7200000)
  assert.equal(r2.added.length, 0)
})

test('rodada que llega sin km se cuenta cuando ya trae la distancia', () => {
  const t0 = Date.UTC(2026, 11, 20, 12)
  const b = importRides(newBike(), [], t0 - 1000).bike
  let r = importRides(b, [{ id: 'z', start: t0, end: t0 + 1800000, km: 0 }], t0 + 1900000)
  assert.equal(r.added.length, 0)
  r = importRides(r.bike, [{ id: 'z', start: t0, end: t0 + 1800000, km: 4.2 }], t0 + 3600000)
  assert.deepEqual(r.added, [4.2])
})

test('una rodada ya contada no se cuenta dos veces aunque se olviden las vistas', () => {
  const t0 = Date.UTC(2026, 11, 20, 12)
  const b = importRides(newBike(), [], t0 - 1000).bike
  const ride = { id: 'y', start: t0, end: t0 + 1800000, km: 3.5 }
  let r = importRides(b, [ride], t0 + 1900000)
  assert.deepEqual(r.added, [3.5])
  r = importRides(Object.assign({}, r.bike, { seen: [] }), [ride], t0 + 2000000)
  assert.equal(r.added.length, 0)
})

test('cambio desde el teléfono: cargada, autonomía y km que le quedan; una sola vez', async () => {
  const { applyPhoneEdit } = await import('../utils/bike.js')
  const T = 1_800_000_000_000
  let b = bikeAddKm(bikeAddKm(newBike(), 6, T), 6.4, T + 3600000)
  assert.equal(bikeState(b, T + 7200000).remaining, 37.6)
  // Cargada en el teléfono
  const c = applyPhoneEdit(b, { id: T + 8000000, chargeTs: T + 8000000 })
  assert.equal(bikeState(c, T + 9000000).remaining, 50)
  assert.equal(c.chargeTs, T + 8000000)
  assert.equal(applyPhoneEdit(c, { id: T + 8000000, chargeTs: T + 8000000 }), c) // ya aplicado
  // Autonomía 60 y le quedan 45
  const d = applyPhoneEdit(c, { id: T + 9000000, rangeKm: 60, leftKm: 45 })
  const s = bikeState(d, T + 9500000)
  assert.equal(s.remaining, 45); assert.equal(d.rangeKm, 60); assert.equal(d.importFrom, T + 9000000)
  assert.equal(applyPhoneEdit(d, null), d)
})
