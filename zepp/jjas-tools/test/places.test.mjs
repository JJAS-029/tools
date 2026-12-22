import test from 'node:test'
import assert from 'node:assert/strict'
import { placesList, savePlace, clearPlace, isSaved, distM, bearing, cardLong, cardShort, turn, fmtDist, DEFAULT_PLACES } from '../utils/places.js'

test('distancia y rumbo: Zócalo → Bellas Artes (~1 km al oeste-noroeste)', () => {
  const zocalo = [19.4326, -99.1332]
  const bellas = [19.4352, -99.1412]
  const d = distM(...zocalo, ...bellas)
  assert.ok(d > 850 && d < 950, String(d))
  const b = bearing(...zocalo, ...bellas)
  assert.ok(b > 280 && b < 300, String(b))
  assert.equal(cardLong(b), 'al oeste')
  assert.equal(cardShort(0), 'N')
  assert.equal(cardLong(44), 'al noreste')
})

test('la flecha gira lo más corto', () => {
  assert.equal(turn(10, 350), 20)
  assert.equal(turn(350, 10), -20)
  assert.equal(turn(90, 90), 0)
  assert.equal(turn(180, 0), 180)
})

test('lugares: los de fábrica, guardar y olvidar', () => {
  let l = placesList(null)
  assert.equal(l.length, DEFAULT_PLACES.length)
  assert.equal(isSaved(l[0]), false)
  l = savePlace(l, 'bike', 19.4, -99.1, 1000)
  assert.equal(isSaved(l[0]), true)
  assert.equal(l[0].ts, 1000)
  assert.equal(placesList(l).length, DEFAULT_PLACES.length) // no duplica
  l = clearPlace(l, 'bike')
  assert.equal(isSaved(l[0]), false)
  assert.equal(l[0].name, 'Bici')
})

test('distancias en texto', () => {
  assert.equal(fmtDist(349.6), '350 m')
  assert.equal(fmtDist(1234), '1.2 km')
  assert.equal(fmtDist(15400), '15 km')
})
