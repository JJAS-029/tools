import test from 'node:test'
import assert from 'node:assert/strict'
import {
  lbToKg, kgToLb, setText, grouped, samePlan, planText, fmtClock, routineFor, newSession, nextSet,
  logSet, undoLast, undoTarget, toggleUnit, stepWeight, stepReps, summary, payload, progress, fmtDay,
} from '../utils/gym.js'

const R = {
  dia: '20261221', plan: 'Plan', nombre: 'Lunes: Torso A',
  ejercicios: [
    { id: 'a', nombre: 'Press inclinado', original: '上斜哑铃推胸', descanso: 90, unidad: 'kg', series: [{ kg: 52, reps: 8 }, { kg: 52, reps: 8 }] },
    { id: 'b', nombre: 'Dominadas', original: 'Dominadas', descanso: 60, unidad: 'kg', series: [{ kg: 0, reps: 10 }] },
  ],
}

test('conversiones y textos', () => {
  assert.equal(lbToKg(70), 31.75)
  assert.equal(kgToLb(31.8), 70)
  assert.equal(setText({ kg: 31.75, reps: 10, lb: 70 }), '31.75×10 (70 lb)')
  assert.equal(setText({ kg: 0, reps: 10 }), '10 reps')
  assert.equal(grouped([{ kg: 52, reps: 8 }, { kg: 52, reps: 8 }, { kg: 52, reps: 7 }]), '2 series de 52×8 · 52×7')
  assert.ok(samePlan([{ kg: 31.75, reps: 10 }], [{ kg: 31.8, reps: 10 }]))
  assert.equal(planText(R.ejercicios[0]), '2×8 · 52 kg')
  assert.equal(fmtClock(65), '1:05')
  assert.equal(fmtDay('20261221'), '21 dic')
})

test('la semana se repite sin conexión', () => {
  const week = { ciclo: 3, semana: [
    { dia: '20261221', nombre: 'A', ejercicios: [1] }, { dia: '20261222', nombre: 'Descanso', ejercicios: [] },
    { dia: '20261223', nombre: 'B', ejercicios: [2] }, { dia: '20261224', nombre: 'A', ejercicios: [1] },
    { dia: '20261225', nombre: 'x', ejercicios: [] }, { dia: '20261226', nombre: 'x', ejercicios: [] }, { dia: '20261227', nombre: 'x', ejercicios: [] },
  ] }
  assert.equal(routineFor(week, '20261223').nombre, 'B')
  assert.equal(routineFor(week, '20261229').nombre, 'B') // 8 días después: 8 % 3 = 2
  assert.equal(routineFor(week, '20270101').nombre, 'B') // cruza el año: 11 % 3 = 2
  assert.equal(routineFor(week, '20261220'), null)
  assert.equal(routineFor(null, '20261221'), null)
})

test('series, deshacer y unidades', () => {
  let s = newSession(R, 1000)
  assert.deepEqual(nextSet(s), { kg: 52, reps: 8 })
  s = logSet(s, { kg: 54, reps: 8 })
  assert.deepEqual(nextSet(s), { kg: 54, reps: 8 }) // el peso que de verdad usas
  s = logSet(s, { kg: 54, reps: 7 })
  assert.deepEqual(nextSet(s), { kg: 54, reps: 7 }) // pasado el plan: repite la última
  s.i = 1
  assert.equal(undoTarget(s), 0)
  s = undoLast(s)
  assert.equal(s.i, 0)
  assert.equal(s.d[0].length, 1)
  const t = toggleUnit(s, { kg: 31.75, reps: 10 })
  assert.equal(t.ses.u[0], 'lb')
  assert.equal(t.draft.lb, 70)
  const up = stepWeight(t.draft, 'lb', 1)
  assert.deepEqual([up.lb, up.kg], [75, 34.02])
  assert.equal(stepWeight({ kg: 20, reps: 8 }, 'kg', -1).kg, 19)
  assert.equal(stepWeight({ kg: 20, reps: 8 }, 'kg', 1).kg, 22.5)
  assert.equal(stepWeight({ kg: 0, reps: 8 }, 'kg', -1).kg, 0)
  assert.equal(stepReps({ kg: 0, reps: 1 }, -1).reps, 1)
  assert.equal(progress(s), '1 de 2 ejercicios · 1 serie')
})

test('resumen para copiar y envío a la PC', () => {
  let s = newSession(R, 1000)
  s = logSet(s, { kg: 52, reps: 8 })
  s = logSet(s, { kg: 52, reps: 8 })
  s.e = 2000
  const sum = summary(s)
  assert.deepEqual(sum[0], { nombre: 'Press inclinado', original: '上斜哑铃推胸', hecho: '2 series de 52×8', cambio: false, plan: '2 series de 52×8' })
  assert.equal(sum[1].hecho, 'no hecho')
  assert.equal(sum[1].cambio, true)
  assert.equal(sum[1].original, '')
  const p = payload(s)
  assert.equal(p.ejercicios[0].series.length, 2)
  assert.equal(p.fin, 2000)
})
