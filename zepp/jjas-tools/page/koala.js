// Koala y agentes: your PC's Koala, who is working, Claude/Gemini quotas, and Claude's permission
// requests answered from the wrist. Reads every 15 s only while this screen is open.
import { BasePage } from '@zeppos/zml/base-page'
import { makeScreen, C, toast, buzz, bigBuzz } from '../utils/ui'

const EVERY_MS = 15000
const CLAUDE = 0xf49d73
const GEMINI = 0x7cacf8
const GREEN = 0x6dd58c

/** Same thresholds as the Galaxy/monitor_cel: amber at ≤25 % free, red at ≤10 %. */
const quotaColor = (free, base) => (free <= 10 ? C.error : free <= 25 ? C.warn : base)
const needColor = (v) => (v < 25 ? C.error : v < 50 ? C.warn : GREEN)
const free = (q) => (q && typeof q.pct === 'number' ? Math.max(0, 100 - Math.round(q.pct)) : null)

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
    this.seenPermission = null
    this.draw()
    this.load()
    this.start()
  },
  onResume() { this.start(); this.load() },
  onPause() { this.stop() },
  onDestroy() { this.stop() },
  start() { this.stop(); this.timer = setInterval(() => this.load(), EVERY_MS) },
  stop() { if (this.timer) { clearInterval(this.timer); this.timer = null } },

  load() {
    this.request({ method: 'koala' }, { timeout: 12000 })
      .then((r) => {
        if (r && r.ok) {
          this.data = r.state; this.hasToken = r.hasToken; this.error = null; this.lastOk = Date.now()
          const p = r.state && r.state.permiso
          if (p && p.id !== this.seenPermission) { this.seenPermission = p.id; bigBuzz() } // Claude is asking: buzz once
        } else this.error = (r && r.error) || 'offline'
        this.draw()
      })
      .catch(() => { this.error = 'offline'; this.draw() })
  },

  answer(id, allow) {
    buzz()
    this.request({ method: 'answer', params: { id, allow } }, { timeout: 12000 })
      .then((r) => {
        toast(r && r.ok ? (allow ? 'Permitido' : 'Denegado') : r && r.code === 403 ? 'Token incorrecto: revísalo en ajustes' : 'Ya no estaba pendiente o sin PC')
        this.load()
      })
      .catch(() => toast('Sin conexión con la PC'))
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
      s.card('Reintentar', null, { onClick: () => this.load() })
      s.end()
      return
    }
    if (this.error) s.note(`Sin conexión · último dato hace ${Math.round((Date.now() - this.lastOk) / 60000)} min`)

    // Claude is asking: first thing on screen.
    const p = d.permiso
    if (p && p.id) {
      s.stripe(CLAUDE, 'Claude pide permiso', `${p.herramienta || 'Herramienta'}${p.proyecto ? ' · ' + p.proyecto : ''}\n${String(p.resumen || '').slice(0, 140)}`)
      if (!this.hasToken) s.note('Falta el token en los ajustes de la app Zepp para responder')
      s.card('Permitir', null, { bg: C.primary, fg: C.onPrimary, onClick: () => this.answer(p.id, true) })
      s.card('Denegar', null, { bg: C.variant, onClick: () => this.answer(p.id, false) })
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
    s.card('Actualizar', null, { bg: C.variant, onClick: () => { buzz(); this.load() } })
    s.note('Se actualiza cada 15 s mientras la ves')
    s.end()
  },
}))
