// Gym: today's KeepStrong routine (from the PC; the saved cycle repeats when there's no connection),
// start or continue the session, and the finished sessions still to copy into KeepStrong.
import { BasePage } from '@zeppos/zml/base-page'
import { push } from '@zos/router'
import { makeScreen, C, toast, buzz } from '../utils/ui'
import { store } from '../utils/store'
import { routineFor, dayStr, planText, newSession, progress, fmtDay } from '../utils/gym'
import { sendPending, toCopy, unsent } from '../utils/gymwatch'

const ERR = {
  sin_pc: 'Configura la PC en la app Zepp (JJAS Tools → Ajustes)',
  token: 'Token incorrecto: revísalo en los ajustes de la app Zepp',
  pc: 'La PC no pudo leer KeepStrong',
  offline: 'Sin conexión con la PC',
}

function ago(ts) {
  const m = Math.round((Date.now() - ts) / 60000)
  return m < 1 ? 'ahora' : m < 60 ? `hace ${m} min` : m < 1440 ? `hace ${Math.round(m / 60)} h` : `hace ${Math.round(m / 1440)} d`
}

Page(BasePage({
  build() {
    this.s = makeScreen()
    this.loading = true
    this.error = null
    // The week is read once a day (or with «Actualizar»); today's routine is already saved otherwise
    const week = store.gymWeek()
    if (week && dayStr(new Date(week.at)) === dayStr(new Date())) this.loading = false
    this.draw()
    if (this.loading) this.load(false)
    sendPending(this)
  },
  onResume() { this.draw() },

  load(fresh) {
    this.loading = true
    this.request({ method: 'gym_hoy', params: { fresh } }, { timeout: 25000 })
      .then((r) => {
        if (r && r.ok) {
          store.setGymWeek({ at: Date.now(), plan: r.plan || '', ciclo: r.ciclo || 7, semana: r.semana || [] })
          this.error = null
          if (fresh) toast('Rutina actualizada')
        } else this.error = (r && r.error) || 'pc'
      })
      .catch(() => { this.error = 'offline' })
      .then(() => { this.loading = false; this.draw() })
  },

  start(r) {
    buzz()
    store.setGymSes(newSession(r, Date.now()))
    push({ url: 'page/gymset' })
  },

  draw() {
    const s = this.s
    s.clear()
    s.title('Gym')
    const ses = store.gymSes()
    if (ses) {
      s.card(`Seguir: ${ses.r.nombre || 'sesión'}`, progress(ses), { bg: C.primary, fg: C.onPrimary, subFg: C.onPrimary,
        onClick: () => push({ url: 'page/gymset' }) })
    }

    toCopy().forEach((x) => {
      s.card('Por copiar a KeepStrong', `${x.nombre || 'Sesión'} · ${fmtDay(x.dia)}`, { bg: C.variant, subFg: C.warn,
        onClick: () => push({ url: 'page/gymsum', params: String(x.id) }) })
    })

    const week = store.gymWeek()
    const r = routineFor(week, dayStr(new Date()))
    if (!r) {
      s.info(this.loading ? 'Cargando la rutina…' : 'Sin rutina guardada', this.error ? ERR[this.error] || ERR.offline : '')
    } else if (!r.ejercicios.length) {
      s.info('Hoy toca descanso', r.nombre && !/descanso/i.test(r.nombre) ? r.nombre : '')
    } else {
      s.info(r.nombre || 'Rutina de hoy', r.plan ? r.plan : '')
      if (!ses) s.card('Empezar', `${r.ejercicios.length} ejercicios`, { bg: C.primary, fg: C.onPrimary, subFg: C.onPrimary, onClick: () => this.start(r) })
      r.ejercicios.forEach((e) => s.stripe(C.primary, e.nombre, planText(e)))
    }

    const n = unsent()
    if (n) s.note(`${n === 1 ? '1 sesión pendiente' : n + ' sesiones pendientes'} de subir a la PC`)
    if (week) s.note(`${this.error ? ERR[this.error] || ERR.offline : 'Rutina de KeepStrong'} · ${ago(week.at)}`)
    s.card(this.loading ? 'Actualizando…' : 'Actualizar desde la PC', null, { bg: C.variant, onClick: () => { if (!this.loading) { buzz(); this.load(true) } } })
    s.end()
  },
}))
