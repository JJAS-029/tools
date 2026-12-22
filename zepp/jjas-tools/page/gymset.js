// Gym: the set in front of you. Weight (kg or lb) and reps with − / +, «Hecha» starts the rest
// (it vibrates when it ends, also with the screen off: the alarm opens this screen with 'descanso').
// Exercises in any order, undo the last set, finish (hold) into the summary to copy.
import { BasePage } from '@zeppos/zml/base-page'
import { back, replace } from '@zos/router'
import { makeScreen, C, toast, buzz, bigBuzz } from '../utils/ui'
import { store } from '../utils/store'
import {
  nextSet, logSet, undoLast, undoTarget, toggleUnit, stepWeight, stepReps, setText, planText, fmtClock, fmtKg, kgToLb, progress,
} from '../utils/gym'
import { startRest, stopRest, restLeft, dropRestAlarm, finishSession } from '../utils/gymwatch'

const weightText = (d, unit) => (unit === 'lb' ? `${fmtKg(d.lb != null ? d.lb : kgToLb(d.kg))} lb` : d.kg ? `${fmtKg(d.kg)} kg` : 'Peso corporal')

Page(BasePage({
  onInit(params) { this.alert = params === 'descanso' },
  build() {
    this.s = makeScreen()
    this.mode = 'set'
    this.ses = store.gymSes()
    if (!this.ses) { back(); return }
    this.draft = nextSet(this.ses)
    if (this.alert) { stopRest(); bigBuzz() }
    this.draw()
    this.tick()
  },
  onResume() { this.ses = store.gymSes(); if (this.ses) this.tick() },
  onPause() { this.stopTick() },
  onDestroy() { this.stopTick() },

  stopTick() { if (this.timer) { clearInterval(this.timer); this.timer = null } },
  /** The rest countdown, every second while this screen is visible. */
  tick() {
    this.stopTick()
    const show = () => {
      if (!this.rest) return
      const left = restLeft()
      if (left > 0 && left <= 2) dropRestAlarm() // we're watching: buzz here, don't reopen the screen
      if (left > 0) this.rest(`Descanso ${fmtClock(left)}`, C.warn)
      else if (store.gymRest()) { stopRest(); bigBuzz(); this.rest('¡A la siguiente serie!', C.primary) }
    }
    show()
    this.timer = setInterval(show, 1000)
  },

  save(ses) { this.ses = ses; store.setGymSes(ses) },

  done() {
    const ex = this.ses.r.ejercicios[this.ses.i]
    this.save(logSet(this.ses, this.draft))
    buzz()
    startRest(ex.descanso || 90)
    this.draft = nextSet(this.ses)
    this.draw()
  },

  undo() {
    const i = undoTarget(this.ses)
    if (i < 0) return
    stopRest()
    this.save(undoLast(this.ses))
    this.draft = nextSet(this.ses)
    toast('Serie quitada')
    this.draw()
  },

  go(i) {
    const n = Object.assign({}, this.ses, { i })
    this.save(n)
    this.draft = nextSet(n)
    this.mode = 'set'
    this.draw()
  },

  finish() {
    const id = finishSession(this)
    replace({ url: 'page/gymsum', params: String(id) })
  },

  discard() {
    stopRest()
    store.setGymSes(null)
    toast('Sesión descartada')
    back()
  },

  draw() {
    const s = this.s
    s.clear()
    this.rest = null
    const ses = this.ses
    const exs = ses.r.ejercicios
    if (this.mode === 'list') return this.drawList()

    const ex = exs[ses.i]
    s.title(ex.nombre)
    const did = ses.d[ses.i]
    const n = did.length + 1
    s.note(`Serie ${n} de ${ex.series.length}${n > ex.series.length ? ' (extra)' : ''} · plan ${planText(ex)}`)
    this.rest = s.live('', 34, C.warn)

    const unit = ses.u[ses.i]
    const setW = s.stepper(weightText(this.draft, unit),
      () => { this.draft = stepWeight(this.draft, unit, -1); setW(weightText(this.draft, unit)) },
      () => { this.draft = stepWeight(this.draft, unit, 1); setW(weightText(this.draft, unit)) })
    const setR = s.stepper(`${this.draft.reps} reps`,
      () => { this.draft = stepReps(this.draft, -1); setR(`${this.draft.reps} reps`) },
      () => { this.draft = stepReps(this.draft, 1); setR(`${this.draft.reps} reps`) })

    s.card('Hecha', `Descanso ${fmtClock(ex.descanso || 90)}`, { bg: C.primary, fg: C.onPrimary, subFg: C.onPrimary, onClick: () => this.done() })
    if (did.length) s.note(`Hechas: ${did.map(setText).join(' · ')}`)

    const nextIdx = exs.findIndex((e, k) => k > ses.i && ses.d[k].length < e.series.length)
    if (did.length >= ex.series.length && nextIdx >= 0) {
      s.card(`Siguiente: ${exs[nextIdx].nombre}`, planText(exs[nextIdx]), { onClick: () => { buzz(); this.go(nextIdx) } })
    }
    s.card('Ejercicios', progress(ses), { onClick: () => { this.mode = 'list'; this.draw() } })
    s.card(unit === 'lb' ? 'Cambiar a kg' : 'Cambiar a lb', 'Para esta máquina', { bg: C.variant, onClick: () => {
      const t = toggleUnit(this.ses, this.draft)
      this.save(t.ses); this.draft = t.draft; this.draw()
    } })
    const u = undoTarget(ses)
    if (u >= 0) {
      const last = ses.d[u][ses.d[u].length - 1]
      s.card('Deshacer última serie', `${exs[u].nombre}: ${setText(last)}`, { bg: C.variant, onClick: () => this.undo() })
    }
    if (restLeft() > 0) s.card('Saltar descanso', null, { bg: C.variant, onClick: () => { stopRest(); this.rest('') } })
    s.card('Terminar sesión', 'Mantén presionado', { bg: C.variant, subFg: C.warn, onLong: () => this.finish() })
    s.end()
    this.tick()
  },

  /** Any exercise, any order. */
  drawList() {
    const s = this.s
    const ses = this.ses
    s.title('Ejercicios')
    this.rest = s.live('', 30, C.warn)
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
