// Koala y agentes: your PC's Koala, who is working, Claude/Gemini quotas, and Claude's permission
// requests answered from the wrist. Reads every 15 s only while this screen is open; slower when the
// PC doesn't answer (30 s → 1 → 2 min), never without a PC address, and it pauses after 10 min
// without a touch. It redraws only when something changed (the scroll stays where you left it).
import { BasePage } from '@zeppos/zml/base-page'
import { makeScreen, C, toast, buzz, bigBuzz } from '../utils/ui'

const EVERY_MS = 15000
const BACKOFF_MS = [15000, 30000, 60000, 120000]
const IDLE_MS = 10 * 60000
const CLAUDE = 0xf49d73
const GEMINI = 0x7cacf8
const GREEN = 0x6dd58c

/** Same thresholds as the Galaxy/monitor_cel: amber at ≤25 % free, red at ≤10 %. */
const quotaColor = (free, base) => (free <= 10 ? C.error : free <= 25 ? C.warn : base)
const needColor = (v) => (v < 25 ? C.error : v < 50 ? C.warn : GREEN)
const free = (q) => (q && typeof q.pct === 'number' ? Math.max(0, 100 - Math.round(q.pct)) : null)
const clip = (t, n) => (t.length > n ? t.slice(0, n - 1) + '…' : t)

function until(ts) {
  if (!ts) return ''
  const m = Math.max(0, Math.round((ts - Date.now()) / 60000))
  return m < 60 ? `se renueva en ${m} min` : m < 1440 ? `se renueva en ${Math.floor(m / 60)} h` : `se renueva en ${Math.floor(m / 1440)} d`
}

Page(BasePage({
  build() {
    this.s = makeScreen()
    this.data = null
    this.error = null
    this.lastOk = 0
    this.fails = 0
    this.seenPermission = null
    this.answering = false
    this.paused = false
    this.touched = Date.now()
    this.shown = ''
    this.draw()
    this.load()
  },
  onResume() { if (this.s && !this.timer && !this.inFlight) { this.touched = Date.now(); this.load() } },
  onPause() { this.stop() },
  onDestroy() { this.stop() },
  stop() { if (this.timer) { clearTimeout(this.timer); this.timer = null } },

  /** Next read: 15 s, slower after failures; none without a PC or after 10 min untouched. */
  next() {
    this.stop()
    if (this.error === 'sin_pc') return
    if (Date.now() - this.touched > IDLE_MS) { this.paused = true; this.redraw(); return }
    const wait = this.error ? BACKOFF_MS[Math.min(this.fails, BACKOFF_MS.length - 1)] : EVERY_MS
    this.timer = setTimeout(() => this.load(), wait)
  },

  /** A touch: the user is here (resets the 10 min pause). */
  wake() {
    this.touched = Date.now()
    if (this.paused) { this.paused = false; this.fails = 0 }
  },

  load() {
    if (this.inFlight) return
    this.inFlight = true
    this.stop()
    this.request({ method: 'koala' }, { timeout: 12000 })
      .then((r) => {
        if (r && r.ok) {
          this.data = r.state; this.hasToken = r.hasToken; this.error = null; this.lastOk = Date.now(); this.fails = 0
          const p = r.state && r.state.permiso
          if (p && p.id !== this.seenPermission) { this.seenPermission = p.id; this.touched = Date.now(); bigBuzz() } // Claude is asking: buzz once
        } else { this.error = (r && r.error) || 'offline'; this.fails++ }
      })
      .catch(() => { this.error = 'offline'; this.fails++ })
      .then(() => { this.inFlight = false; this.redraw(); this.next() })
  },

  /** Draws only if what's on screen would change. */
  redraw() {
    const key = JSON.stringify([this.error, this.data, this.hasToken, this.answering, this.paused,
      this.error ? Math.round((Date.now() - this.lastOk) / 60000) : 0])
    if (key === this.shown) return
    this.shown = key
    this.draw()
  },

  answer(id, allow) {
    if (this.answering) return
    this.wake()
    buzz()
    this.answering = true
    this.redraw()
    this.request({ method: 'answer', params: { id, allow } }, { timeout: 12000 })
      .then((r) => {
        toast(r && r.ok ? (allow ? 'Permitido' : 'Denegado') : r && r.code === 403 ? 'Token incorrecto: revísalo en ajustes' : 'Ya no estaba pendiente o sin PC')
      })
      .catch(() => toast('Sin conexión con la PC'))
      .then(() => { this.answering = false; this.load() })
  },

  draw() {
    const s = this.s
    s.clear()
    s.title('Koala y agentes')
    if (this.error === 'sin_pc') {
      s.info('Configura tu PC', 'En la app Zepp: JJAS Tools → Ajustes → dirección de la PC y token')
      s.end()
      return
    }
    const d = this.data
    if (!d) {
      s.info(this.error ? 'Sin conexión con la PC' : 'Conectando…', this.error ? '¿El teléfono está en el mismo Wi‑Fi que la PC?' : '')
      s.card('Reintentar', null, { onClick: () => { this.wake(); this.fails = 0; this.load() } })
      s.end()
      return
    }
    if (this.error) s.note(`Sin conexión · último dato hace ${Math.round((Date.now() - this.lastOk) / 60000)} min`)

    // Claude is asking: first thing on screen.
    const p = d.permiso
    if (p && p.id) {
      s.stripe(CLAUDE, 'Claude pide permiso', `${p.herramienta || 'Herramienta'}${p.proyecto ? ' · ' + p.proyecto : ''}\n${clip(String(p.resumen || ''), 160)}`)
      if (!this.hasToken) s.note('Falta el token en los ajustes de la app Zepp para responder')
      else if (this.answering) s.info('Enviando…', null, C.dim)
      else {
        // Permitir se mantiene presionado: un toque que cae justo cuando llega el permiso no aprueba nada
        s.card('Permitir', 'Mantén presionado', { bg: C.primary, fg: C.onPrimary, subFg: C.onPrimary, onLong: () => this.answer(p.id, true) })
        s.card('Denegar', null, { bg: C.variant, onClick: () => this.answer(p.id, false) })
      }
    }

    const who = d.claudeNecesita ? 'Claude te necesita'
      : d.claude && d.antigravityActivo ? 'Claude y Antigravity trabajan'
        : d.claude ? 'Claude trabajando' : d.antigravityActivo ? 'Antigravity trabajando' : 'Nadie trabaja ahora'
    s.info(who, d.sistema && d.sistema.host ? `PC: ${d.sistema.host}` : '')

    const n = d.necesidades || {}
    s.stripe(needColor(n.saciedad), `Comida ${n.saciedad}%`, null)
    s.stripe(needColor(n.animo), `Ánimo ${n.animo}%`, null)
    s.stripe(needColor(n.energia), `Energía ${n.energia}%`, null)

    const u = d.uso || {}
    const c5 = free(u.cinco); const cw = free(u.semana)
    if (c5 != null) s.stripe(quotaColor(c5, CLAUDE), `Claude · 5 h: ${c5}% libre`, until(u.cinco && u.cinco.reinicio))
    if (cw != null) s.stripe(quotaColor(cw, CLAUDE), `Claude · semana: ${cw}% libre`, until(u.semana && u.semana.reinicio))
    const g = ((d.antigravity && d.antigravity.modelos) || [])
    g.forEach((m) => {
      if (typeof m.restantePct !== 'number') return
      s.stripe(quotaColor(m.restantePct, GEMINI), `${m.nombre}: ${m.restantePct}% libre`, until(m.reinicio))
    })
    s.card('Actualizar', null, { bg: C.variant, onClick: () => { buzz(); this.wake(); this.fails = 0; this.load() } })
    s.note(this.paused ? 'En pausa tras 10 min sin tocar: toca Actualizar' : 'Se actualiza cada 15 s mientras la ves')
    s.end()
  },
}))
