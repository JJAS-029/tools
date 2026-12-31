// Notas de voz: las de WhatsApp suenan solas en tus audífonos (lo hace JJAS Tools del teléfono).
// Aquí: repetir la última, detenerla y prender/apagar, sin sacar el teléfono.
import { BasePage } from '@zeppos/zml/base-page'
import { makeScreen, C, toast, buzz } from '../utils/ui'
import { fmtSince } from '../utils/places'
import { phoneRequest } from '../utils/phone'

const URL = 'http://127.0.0.1:4790/nota'

Page(BasePage({
  build() {
    this.s = makeScreen()
    this.st = null
    this.error = null
    this.draw()
    this.ask('')
  },
  onResume() { if (this.s) this.ask('') },

  onDestroy() { this.dead = true },

  ask(action) {
    if (this.busy) { if (action) toast('Un momento…'); return }
    if (action) buzz()
    this.busy = true
    phoneRequest(this, { method: 'get', url: URL + action, timeout: 8000 })
      .then((r) => {
        const b = typeof r.body === 'string' ? JSON.parse(r.body) : r.body
        if (r.status !== 200 || !b) { this.error = 'sin_app'; return }
        if (b.ok === false && b.error === 'sin_nota') { toast('Aún no hay nota guardada'); return }
        if (b.ok === false && b.error === 'sin_audifonos') { toast('Conecta tus audífonos: sin ellos no suena'); return }
        this.st = b; this.error = null
      })
      .catch(() => { this.error = 'sin_app' })
      .then(() => { this.busy = false; if (!this.dead) this.draw() })
  },

  draw() {
    const s = this.s
    s.clear()
    s.title('Notas de voz')
    const st = this.st
    if (this.error) {
      s.info('Sin teléfono', 'Abre JJAS Tools en el teléfono')
      s.card('Reintentar', null, { onClick: () => { this.ask('') } })
      s.end()
      return
    }
    if (!st) { s.info('Buscando…', ''); s.end(); return }
    if (!st.access) s.note('Falta dar permisos en JJAS Tools del teléfono (tarjeta «Notas de voz»)')
    s.stripe(st.enabled ? (st.headphones ? 0x6dd58c : C.warn) : C.dim,
      st.enabled ? (st.headphones ? 'Activado · audífonos ✓' : 'Activado · sin audífonos') : 'Apagado',
      st.enabled && !st.headphones ? 'Conecta tus audífonos: sin ellos no suenan' : null)
    if (st.has) s.note(`Última: ${st.from || 'WhatsApp'} · ${fmtSince(Date.now() - st.ts)}`)
    if (st.playing) s.card('■ Detener', null, { bg: C.primary, fg: C.onPrimary, onClick: () => { this.ask('/detener') } })
    else s.card('▶ Repetir última', !st.headphones ? 'Conecta tus audífonos' : st.has ? st.from || null : 'Aún no hay',
      st.headphones ? { bg: C.primary, fg: C.onPrimary, subFg: C.onPrimary, onClick: () => { this.ask('/repetir') } }
        : { bg: C.variant, subFg: C.warn, onClick: () => { this.ask('/repetir') } })
    s.card(st.enabled ? 'Apagar' : 'Prender', st.enabled ? 'No suenan solas' : 'Suenan solas con audífonos', { bg: C.variant,
      onClick: () => { this.ask(`/activar?on=${st.enabled ? 0 : 1}`) } })
    s.card('Actualizar', null, { bg: C.variant, onClick: () => { this.ask('') } })
    s.end()
  },
}))
