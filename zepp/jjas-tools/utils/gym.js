// Gym: pure logic (no @zos imports, tested with node). Today's KeepStrong routine comes from the PC
// (/api/gym/hoy through the Zepp app); the session is done on the watch and ends in a summary to copy
// by hand into KeepStrong (its API can't save strength workouts). Weights are always kept in kg;
// `lb` is what you typed when the machine is in pounds.
//
// Session: { r: routine, s: start, e: end (0 = going), i: current exercise, l: exercise of the last
//            logged set (-1), d: [[{kg, reps, lb?}] per exercise], u: ['kg'|'lb' per exercise] }

export const KG_PER_LB = 0.45359237

/** 70 lb → 31.75 (2 decimals, like KeepStrong). */
export const lbToKg = (lb) => Math.round(lb * KG_PER_LB * 100) / 100
/** 31.8 kg → 70 (nearest half pound). */
export const kgToLb = (kg) => Math.round((kg / KG_PER_LB) * 2) / 2
/** "52", "31.75", "61.36". */
export const fmtKg = (kg) => String(Math.round(kg * 100) / 100)
/** +/- step: 1 kg on light weights, 2.5 on heavy; 2.5 lb / 5 lb. */
export const kgStep = (kg) => (kg < 20 ? 1 : 2.5)
export const lbStep = (lb) => (lb < 40 ? 2.5 : 5)

/** "31.75×10 (70 lb)", "52×8" or "10 reps" (body weight). */
export function setText(g) {
  if (!g.kg && g.lb == null) return `${g.reps} reps`
  return `${fmtKg(g.kg)}×${g.reps}` + (g.lb != null ? ` (${fmtKg(g.lb)} lb)` : '')
}

const sameSet = (a, b) => a.kg === b.kg && a.reps === b.reps && a.lb === b.lb

/** Equal sets in a row grouped: "2 series de 52×8 · 52×7". */
export function grouped(sets) {
  const out = []
  for (const g of sets) {
    const last = out[out.length - 1]
    if (last && sameSet(last.g, g)) last.n++
    else out.push({ g, n: 1 })
  }
  return out.map(({ g, n }) => (n > 1 ? `${n} series de ${setText(g)}` : setText(g))).join(' · ')
}

/** Same as the plan, allowing for the kg↔lb rounding (70 lb = 31.75 vs 31.8). */
export function samePlan(did, plan) {
  return did.length === plan.length && did.every((a, k) => a.reps === plan[k].reps && Math.abs(a.kg - plan[k].kg) < 0.15)
}

/** "3×8 · 52 kg" (reps range and the heaviest planned set). */
export function planText(e) {
  const sets = e.series || []
  if (!sets.length) return 'sin series'
  const reps = sets.map((g) => g.reps)
  const lo = Math.min(...reps), hi = Math.max(...reps)
  const top = Math.max(...sets.map((g) => g.kg))
  return `${sets.length}×${lo === hi ? lo : lo + '-' + hi}` + (top ? ` · ${fmtKg(top)} kg` : '')
}

/** "1:05". */
export const fmtClock = (sec) => `${Math.floor(sec / 60)}:${String(Math.floor(sec % 60)).padStart(2, '0')}`

/** "20261221" in the watch's local time. */
export function dayStr(d) {
  return `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, '0')}${String(d.getDate()).padStart(2, '0')}`
}

const MONTHS = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sep', 'oct', 'nov', 'dic']
/** "20261221" → "21 dic". */
export const fmtDay = (dia) => `${Number(String(dia).slice(6, 8))} ${MONTHS[Number(String(dia).slice(4, 6)) - 1] || ''}`

const hm = (t) => { const d = new Date(t); return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}` }
/** "18:04 → 18:52 (48 min)". */
export const fmtSpan = (s, e) => `${hm(s)} → ${hm(e)} (${Math.round((e - s) / 60000)} min)`

const daysBetween = (a, b) => {
  const t = (x) => Date.UTC(Number(x.slice(0, 4)), Number(x.slice(4, 6)) - 1, Number(x.slice(6, 8)))
  return Math.round((t(b) - t(a)) / 86400000)
}

/**
 * The routine for [dia] from the saved week (what /api/gym/hoy sent). Past the saved days the
 * cycle repeats, so the watch keeps working without the PC. null = unknown (no week saved).
 * A rest day comes back with no exercises.
 */
export function routineFor(week, dia) {
  const sem = (week && week.semana) || []
  if (!sem.length) return null
  let day = sem.find((x) => x.dia === dia)
  if (!day) {
    const diff = daysBetween(sem[0].dia, dia)
    const cycle = Math.min(Number(week.ciclo) || 7, sem.length)
    if (diff < 0) return null
    day = sem[diff % cycle]
  }
  return { dia, plan: week.plan || '', nombre: day.nombre || '', ejercicios: day.ejercicios || [] }
}

export function newSession(r, now) {
  return { r, s: now, e: 0, i: 0, l: -1, d: r.ejercicios.map(() => []), u: r.ejercicios.map((e) => (e.unidad === 'lb' ? 'lb' : 'kg')) }
}

const copy = (x) => JSON.parse(JSON.stringify(x))

/** Next set: the plan's reps with the weight you're actually using (your last set), or a repeat past the plan. */
export function nextSet(ses) {
  const ex = ses.r.ejercicios[ses.i]
  if (!ex) return null
  const did = ses.d[ses.i]
  const last = did[did.length - 1]
  const plan = ex.series[did.length]
  if (!plan) return last ? copy(last) : ex.series.length ? copy(ex.series[ex.series.length - 1]) : { kg: 0, reps: 10 }
  const g = { kg: plan.kg, reps: plan.reps }
  if (last) { g.kg = last.kg; if (last.lb != null) g.lb = last.lb }
  else if (ses.u[ses.i] === 'lb') g.lb = kgToLb(plan.kg)
  return g
}

export function logSet(ses, set) {
  const n = copy(ses)
  n.d[n.i].push(copy(set))
  n.l = n.i
  return n
}

/** The exercise «Deshacer» would touch (the last one logged, even after moving on), or -1. */
export function undoTarget(ses) {
  const i = ses.l >= 0 ? ses.l : ses.i
  return ses.d[i] && ses.d[i].length ? i : -1
}

export function undoLast(ses) {
  const i = undoTarget(ses)
  if (i < 0) return ses
  const n = copy(ses)
  n.d[i].pop()
  n.i = i
  n.l = i
  return n
}

/** Switches the current exercise between kg and lb (the draft weight is converted). */
export function toggleUnit(ses, draft) {
  const n = copy(ses)
  const d = copy(draft)
  if (n.u[n.i] === 'lb') { n.u[n.i] = 'kg'; delete d.lb }
  else { n.u[n.i] = 'lb'; d.lb = kgToLb(d.kg) }
  return { ses: n, draft: d }
}

/** ± on the weight, in the exercise's unit. */
export function stepWeight(draft, unit, dir) {
  const d = copy(draft)
  if (unit === 'lb') {
    const lb = d.lb != null ? d.lb : kgToLb(d.kg)
    d.lb = Math.max(0, Math.round((lb + dir * lbStep(dir < 0 ? lb - 0.01 : lb)) * 2) / 2)
    d.kg = lbToKg(d.lb)
  } else {
    d.kg = Math.max(0, Math.round((d.kg + dir * kgStep(dir < 0 ? d.kg - 0.01 : d.kg)) * 100) / 100)
    delete d.lb
  }
  return d
}

export const stepReps = (draft, dir) => Object.assign(copy(draft), { reps: Math.max(1, draft.reps + dir) })

/** How far you are: "2 de 6 ejercicios · 7 series". */
export function progress(ses) {
  const sets = ses.d.reduce((a, l) => a + l.length, 0)
  const started = ses.d.filter((l) => l.length).length
  return `${started} de ${ses.d.length} ejercicios · ${sets} ${sets === 1 ? 'serie' : 'series'}`
}

/** One line per exercise for copying into KeepStrong. */
export function summary(ses) {
  return ses.r.ejercicios.map((e, k) => {
    const did = ses.d[k] || []
    return {
      nombre: e.nombre,
      original: e.original && e.original !== e.nombre ? e.original : '',
      hecho: did.length ? grouped(did) : 'no hecho',
      cambio: !samePlan(did, e.series),
      plan: grouped(e.series),
    }
  })
}

/** The session for the PC (gym/stats/reloj_sesiones.json). */
export function payload(ses) {
  return {
    dia: ses.r.dia, nombre: ses.r.nombre, inicio: ses.s, fin: ses.e,
    ejercicios: ses.r.ejercicios.map((e, k) => ({ id: e.id, nombre: e.nombre, series: ses.d[k] })),
  }
}
