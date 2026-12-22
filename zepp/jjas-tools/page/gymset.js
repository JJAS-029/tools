// Gym: the set in front of you. Weight (kg or lb) and reps with − / +, «Hecha» starts the rest
// (it vibrates when it ends, also with the screen off: the alarm opens this screen with 'descanso').
// Exercises in any order, undo the last set, finish (hold) into the summary to copy.
// What you set with − / + is kept in the session (an alarm or the screen going off don't lose it), and
// the countdown only ticks while resting (the end time is kept in memory, not read every second).
import { BasePage } from '@zeppos/zml/base-page'
import { back, replace } from '@zos/router'
import { makeScreen, C, toast, buzz, bigBuzz } from '../utils/ui'
import { store } from '../utils/store'
import {
  nextSet, logSet, undoLast, undoTarget, toggleUnit, stepWeight, stepReps, setText, planText, fmtClock, fmtKg, kgToLb, progress,
} from '../utils/gym'
import { startRest, stopRest, dropRestAlarm, finishSession } from '../utils/gymwatch'

const weightText = (d, unit) => (unit === 'lb' ? `${fmtKg(d.lb != null ? d.lb : kgToLb(d.kg))} lb` : d.kg ? `${fmtKg(d.kg)} kg` : 'Peso corporal')

Page(BasePage({
  onInit(params) { this.alert = params === 'descanso' },
  build() {
    this.s = makeScreen()
    this.mode = 'set'
    if (!this.load()) { back(); return }
    if (this.alert) { stopRest(); bigBuzz() }
    this.draw()
  },
  onResume() {
    if (!this.s) return
    const before = JSON.stringify(this.ses)
    if (!this.load()) { back(); return } // finished or discarded elsewhere
    if (JSON.stringify(this.ses) !== before || this.restUntil !== this.shownRest) this.draw()
    else this.tick()
  },
  onPause() { this.stopTick(); this.flush() },
  onDestroy() { this.stopTick(); this.flush() },

  /** Session, the draft of the next set and the rest end time, from storage. False = no session. */
  load() {
    this.ses = store.gymSes()
    if (!this.ses) return false
    const dr = this.ses.dr
    this.draft = dr && dr.i === this.ses.i && dr.n === this.ses.d[this.ses.i].length ? dr.set : nextSet(this.ses)
    const r = store.gymRest()
    this.restUntil = r ? r.until : 0
    return true
  },

  save(ses) { this.ses = ses; store.setGymSes(ses) },

  /** − / + change the draft; it's written to storage a moment after the last tap (not on every tap). */
  setDraft(d) {
    this.draft = d
    if (this.flushTimer) clearTimeout(this.flushTimer)
    this.flushTimer = setTimeout(() => this.flush(), 1500)
  },
  flush() {
    if (this.flushTimer) { clearTimeout(this.flushTimer); this.flushTimer = null }
    if (!this.ses || !this.draft) return
    const cur = store.gymSes()
    if (!cur || cur.s !== this.ses.s) return
    cur.dr = { i: cur.i, n: cur.d[cur.i].length, set: this.draft }
    this.save(cur)
  },

  stopTick() { if (this.timer) { clearInterval(this.timer); this.timer = null } },
  /** The rest countdown: every second, only while resting and this screen is visible. */
  tick() {
    this.stopTick()
    if (!this.rest || !this.restUntil) return
    const show = () => {
      const left = Math.max(0, Math.ceil((this.restUntil - Date.now()) / 1000))
      if (left > 0 && left <= 2) dropRestAlarm() // we're watching: buzz here, don't reopen the screen
      if (left > 0) { this.rest(`Descanso ${fmtClock(left)}`, C.warn); return }
      this.stopTick()
      stopRest()
      this.restUntil = 0
      bigBuzz()
      this.rest('¡A la siguiente serie!', C.primary)
    }
    show()
    if (this.restUntil) this.timer = setInterval(show, 1000)
  },

  done() {
    const ex = this.ses.r.ejercicios[this.ses.i]
    const ses = logSet(this.ses, this.draft)
    delete ses.dr
    this.save(ses)
    buzz()
    startRest(ex.descanso || 90)
    this.load()
    this.alert = false
    this.draw()
  },

  undo() {
    if (undoTarget(this.ses) < 0) return
    stopRest()
    const ses = undoLast(this.ses)
    delete ses.dr
    this.save(ses)
    this.load()
    toast('Serie quitada')
    this.draw()
  },

  go(i) {
    this.flush()
    const n = Object.assign({}, store.gymSes() || this.ses, { i })
    delete n.dr
    this.save(n)
    this.load()
    this.mode = 'set'
    this.alert = false
    this.draw()
  },

  finish() {
    this.stopTick()
    const id = finishSession()
    replace({ url: 'page/gymsum', params: String(id) })
  },

  discard() {
    this.stopTick()
    stopRest()
    store.setGymSes(null)
    toast('Sesión descartada')
    back()
  },

  draw() {
    const s = this.s
    s.clear()
    this.stopTick()
    this.rest = null
    this.shownRest = this.restUntil
    const ses = this.ses
    const exs = ses.r.ejercicios
    if (this.mode === 'list') return this.drawList()

    const ex = exs[ses.i]
    s.title(ex.nombre)
    const did = ses.d[ses.i]
    const n = did.length + 1
    const complete = did.length >= ex.series.length
    s.note(`Serie ${n} de ${ex.series.length}${complete ? ' (extra)' : ''} · plan ${planText(ex)}`)
    if (this.restUntil > Date.now()) this.rest = s.live('', 34, C.warn)
    else if (this.alert) s.live('¡A la siguiente serie!', 34, C.primary)

    // Plan of this exercise done: the next one first, so an extra set isn't logged by mistake
    const nextIdx = exs.findIndex((e, k) => k !== ses.i && ses.d[k].length < e.series.length)
    if (complete && nextIdx >= 0) {
      s.card(`Siguiente: ${exs[nextIdx].nombre}`, planText(exs[nextIdx]), { bg: C.primary, fg: C.onPrimary, subFg: C.onPrimary,
        onClick: () => { buzz(); this.go(nextIdx) } })
    }

    const unit = ses.u[ses.i]
    const setW = s.stepper(weightText(this.draft, unit),
      () => { this.setDraft(stepWeight(this.draft, unit, -1)); setW(weightText(this.draft, unit)) },
      () => { this.setDraft(stepWeight(this.draft, unit, 1)); setW(weightText(this.draft, unit)) })
    const setR = s.stepper(`${this.draft.reps} reps`,
      () => { this.setDraft(stepReps(this.draft, -1)); setR(`${this.draft.reps} reps`) },
      () => { this.setDraft(stepReps(this.draft, 1)); setR(`${this.draft.reps} reps`) })

    s.card(complete ? 'Hecha (serie extra)' : 'Hecha', `Descanso ${fmtClock(ex.descanso || 90)}`,
      complete ? { onClick: () => this.done() } : { bg: C.primary, fg: C.onPrimary, subFg: C.onPrimary, onClick: () => this.done() })
    if (did.length) s.note(`Hechas: ${did.map(setText).join(' · ')}`)

    s.card('Ejercicios', progress(ses), { onClick: () => { this.flush(); this.mode = 'list'; this.draw() } })
    s.card(unit === 'lb' ? 'Cambiar a kg' : 'Cambiar a lb', 'Para esta máquina', { bg: C.variant, onClick: () => {
      const t = toggleUnit(this.ses, this.draft)
      this.save(t.ses); this.setDraft(t.draft); this.draw()
    } })
    const u = undoTarget(ses)
    if (u >= 0) {
      const last = ses.d[u][ses.d[u].length - 1]
      s.card('Deshacer última serie', `${exs[u].nombre}: ${setText(last)}`, { bg: C.variant, onClick: () => this.undo() })
    }
    if (this.restUntil > Date.now()) {
      s.card('Saltar descanso', null, { bg: C.variant, onClick: () => { stopRest(); this.restUntil = 0; this.draw() } })
    }
    s.card('Terminar sesión', 'Mantén presionado', { bg: C.variant, subFg: C.warn, onLong: () => this.finish() })
    s.end()
    this.tick()
  },

  /** Any exercise, any order. */
  drawList() {
    const s = this.s
    const ses = this.ses
    s.title('Ejercicios')
    if (this.restUntil > Date.now()) this.rest = s.live('', 30, C.warn)
    s.card('‹ Volver a la serie', ses.r.ejercicios[ses.i].nombre, { bg: C.variant, onClick: () => { this.mode = 'set'; this.draw() } })
    ses.r.ejercicios.forEach((e, k) => {
      const did = ses.d[k].length
      const full = did >= e.series.length
      s.card(e.nombre, `${did} de ${e.series.length} series${full ? ' ✓' : ''} · ${planText(e)}`, {
        bg: k === ses.i ? C.primary : full ? C.variant : C.tonal,
        fg: k === ses.i ? C.onPrimary : C.text,
        subFg: k === ses.i ? C.onPrimary : full ? C.primary : C.dim,
        onClick: () => { buzz(); this.go(k) },
      })
    })
    s.card('Descartar sesión', 'Mantén presionado: no se guarda', { bg: C.variant, subFg: C.error, onLong: () => this.discard() })
    s.end()
    this.tick()
  },
}))
