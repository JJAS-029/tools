// node --test test/  (same cases as the Galaxy's MetroDataTest)
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { LINES, ALL_STATIONS, transfersAt, findRoute, stopsOf, legAt, alertMinutes, tripsLeft, money, canPay, crossedLow, plural, onColor, MIN_PER_STOP, MIN_PER_TRANSFER } from '../utils/metro.js'

test('network size', () => {
  assert.equal(LINES.length, 12)
  assert.equal(LINES.reduce((a, l) => a + l.s.length, 0), 195) // official count (a transfer once per line)
  assert.equal(ALL_STATIONS.length, 163)
  assert.deepEqual(transfersAt('Pantitlán'), ['1', '5', '9', 'A'])
})

test('same line', () => {
  const r = findRoute('Zapata', 'Eugenia')
  assert.equal(r.legs.length, 1)
  assert.equal(r.legs[0].line, '3')
  assert.equal(r.stops, 2)
  assert.equal(r.legs[0].toward, 'Indios Verdes')
})

test('one transfer, stops and legs', () => {
  const r = findRoute('Zapata', 'Insurgentes')
  assert.deepEqual(r.legs.map((l) => l.line), ['3', '1'])
  assert.equal(r.legs[0].to, 'Balderas')
  assert.equal(r.legs[1].toward, 'Observatorio')
  assert.equal(r.minutes, r.stops * MIN_PER_STOP + MIN_PER_TRANSFER)
  const st = stopsOf(r)
  assert.equal(st.length, r.stops)
  assert.equal(st[st.length - 1].station, 'Insurgentes')
  assert.ok(st.find((s) => s.station === 'Balderas').transferHere)
  assert.equal(legAt(r, 0).line, '3')
  assert.equal(legAt(r, r.legs[0].stops).line, '1')
})

test('two transfers and no route', () => {
  const r = findRoute('Universidad', 'Ciudad Azteca')
  assert.ok(r.legs.length >= 2)
  assert.equal(r.legs[r.legs.length - 1].line, 'B')
  assert.equal(findRoute('Zapata', 'Zapata'), null)
  assert.equal(findRoute('Zapata', 'Atlantis'), null)
})

test('alert time: the station before yours', () => {
  const r = findRoute('Zapata', 'Insurgentes')
  const n = stopsOf(r).length
  assert.equal(alertMinutes(r, n - 1), null) // one left: no alarm
  assert.equal(alertMinutes(r, 0), (n - 1) * MIN_PER_STOP + MIN_PER_TRANSFER)
})

test('card', () => {
  assert.equal(tripsLeft(3300), 6)
  assert.equal(money(3300), '$33.00')
  assert.equal(money(450), '$4.50')
  assert.ok(!canPay(450))
  assert.ok(crossedLow(1000, 500))
  assert.ok(!crossedLow(500, 0))
  assert.equal(plural(1, 'viaje', 'viajes'), '1 viaje')
  assert.equal(onColor(0xffd54f), 0x000000) // yellow L5: black text
  assert.equal(onColor(0x1a237e), 0xffffff) // a dark color: white text
})
