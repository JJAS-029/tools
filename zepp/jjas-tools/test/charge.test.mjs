import test from 'node:test'
import assert from 'node:assert/strict'
import { chargeStep, chargeInfo, fmtSpan } from '../utils/charge.js'

const H = 3600000

test('una carga: sube, llega a 100, baja → desde cuándo y cuánto duró la anterior', () => {
  const t0 = Date.UTC(2026, 11, 15, 8)
  let st = null
  st = chargeStep(st, 40, t0)
  st = chargeStep(st, 41, t0 + 30000) // rebote de +1 %: aún no cuenta
  assert.equal(st.charging, false)
  st = chargeStep(st, 42, t0 + 60000) // empieza a cargar
  assert.equal(st.charging, true)
  st = chargeStep(st, 100, t0 + 2 * H)
  st = chargeStep(st, 99, t0 + 5 * H) // ya desconectado
  assert.equal(st.charging, false)
  assert.equal(st.unplug.ts, t0 + 2 * H)
  assert.equal(st.unplug.lv, 100)
  // baja varios días
  st = chargeStep(st, 60, t0 + 2 * H + 2 * 24 * H)
  let info = chargeInfo(st, 60, t0 + 2 * H + 2 * 24 * H)
  assert.equal(info.used, 40)
  assert.equal(info.since, 2 * 24 * H)
  assert.equal(Math.round(info.leftMs / H), 72) // 60 % a 20 %/día = 3 d
  // siguiente carga a 12 %
  st = chargeStep(st, 12, t0 + 5 * 24 * H)
  st = chargeStep(st, 14, t0 + 5 * 24 * H + 60000)
  info = chargeInfo(st, 14, t0 + 5 * 24 * H + 60000)
  assert.equal(info.charging, true)
  assert.equal(info.prev.used, 88)
  assert.equal(info.prev.fromLv, 100)
})

test('sin cambios no escribe estado nuevo de nivel, y textos', () => {
  const st = chargeStep(chargeStep(null, 50, 0), 50, 1000)
  assert.equal(st.last.ts, 0)
  assert.equal(fmtSpan(3 * H), '3 h')
  assert.equal(fmtSpan(38 * H), '1 d 14 h')
  assert.equal(fmtSpan(5 * 24 * H + 3 * H), '5 d')
})

test('aviso de la noche: una vez, solo de 21 a 23 y si no alcanza', async () => {
  const { nightWarn } = await import('../utils/charge.js')
  const at = (h) => new Date(2026, 11, 22, h, 0).getTime()
  assert.equal(nightWarn(null, 25, at(20)), null)
  assert.equal(nightWarn(null, 25, at(21)), '2026-12-22')
  assert.equal(nightWarn({ warned: '2026-12-22' }, 25, at(22)), null)
  assert.equal(nightWarn(null, 80, at(21)), null)
  assert.equal(nightWarn({ charging: true }, 10, at(21)), null)
})
