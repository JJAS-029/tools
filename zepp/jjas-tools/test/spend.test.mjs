import test from 'node:test'
import assert from 'node:assert/strict'
import { press, cents, money, summary } from '../utils/spend.js'

const type = (keys) => keys.split('').reduce((s, k) => press(s, k), '')

test('teclado del monto', () => {
  assert.equal(type('12..5'), '12.5')
  assert.equal(type('10.555'), '10.55')
  assert.equal(type('0012'), '12')
  assert.equal(type('.5'), '0.5')
  assert.equal(type('123456789'), '1234567')
  assert.equal(press('12', '<'), '1')
  assert.equal(cents('12.5'), 1250)
  assert.equal(cents('7'), 700)
  assert.equal(cents(''), 0)
})

test('dinero y resumen', () => {
  assert.equal(money(123456), '$1,234.56')
  assert.equal(money(50000), '$500')
  assert.equal(money(-1500), '-$15')
  assert.deepEqual(summary({ limit: 50000, spent: 20000 }).big, '$300')
  assert.equal(summary({ limit: 50000, spent: 45000 }).color, 'warn')
  assert.equal(summary({ limit: 50000, spent: 60000 }).color, 'over')
  assert.equal(summary({ limit: 0, spent: 800 }).color, 'none')
})
