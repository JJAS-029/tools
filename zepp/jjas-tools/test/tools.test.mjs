import test from 'node:test'
import assert from 'node:assert/strict'
import { ordered, move, TOOLS } from '../utils/tools.js'

test('orden guardado, ids viejos fuera y nuevas al final', () => {
  assert.deepEqual(ordered(null).map((t) => t.id), TOOLS.map((t) => t.id))
  assert.deepEqual(ordered(['bike', 'viejo', 'gym', 'bike']).map((t) => t.id), ['bike', 'gym', 'metro', 'koala', 'voice', 'places', 'spend'])
})

test('subir y bajar un lugar', () => {
  assert.deepEqual(move(null, 'bike', -1), ['metro', 'koala', 'bike', 'gym', 'voice', 'places', 'spend'])
  assert.deepEqual(move(null, 'metro', -1), ['metro', 'koala', 'gym', 'bike', 'voice', 'places', 'spend']) // ya es la primera
  assert.deepEqual(move(null, 'metro', 1), ['koala', 'metro', 'gym', 'bike', 'voice', 'places', 'spend'])
  assert.deepEqual(move(null, 'spend', 1), ['metro', 'koala', 'gym', 'bike', 'voice', 'places', 'spend']) // ya es la última
})
