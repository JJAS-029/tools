import { BaseSideService } from '@zeppos/zml/base-side'

// Runs inside the Zepp app on the phone. It does the watch's network requests (httpRequest: the
// Tarjeta MI balance from our Android app) and talks to the PC (monitor_cel) for Koala y agentes.
// The PC address and the watch token live here (Zepp settings page), never on the watch.

function pc() {
  const raw = String(settings.settingsStorage.getItem('pc') || '').trim().replace(/\/+$/, '')
  if (!raw) return ''
  const withScheme = /^https?:\/\//.test(raw) ? raw : 'http://' + raw
  return /:\d+$/.test(withScheme.replace(/^https?:\/\//, '')) ? withScheme : withScheme + ':4747'
}
const token = () => String(settings.settingsStorage.getItem('token') || '').trim().toLowerCase()

async function call(path, init = {}) {
  const base = pc()
  if (!base) throw new Error('sin_pc')
  const res = await fetch({
    url: base + path,
    method: init.method || 'GET',
    headers: { 'X-Koala-Token': token(), ...(init.body ? { 'Content-Type': 'application/json' } : {}) },
    body: init.body ? JSON.stringify(init.body) : undefined,
    timeout: init.timeout || 8000,
  })
  const body = typeof res.body === 'string' ? JSON.parse(res.body) : res.body
  return { status: res.status, body }
}

AppSideService(BaseSideService({
  onRequest(req, res) {
    const m = req && req.method
    if (m === 'eco') return res(null, { ok: true, at: Date.now() })
    // Koala y agentes: the compact reading of the PC.
    if (m === 'koala') {
      return call('/api/reloj')
        .then((r) => res(null, { ok: r.status === 200, state: r.body, hasToken: !!token() }))
        .catch((e) => res(null, { ok: false, error: e.message === 'sin_pc' ? 'sin_pc' : 'offline' }))
    }
    // Claude asks for permission: answer from the watch (needs the token).
    if (m === 'answer') {
      const { id, allow } = req.params || {}
      return call('/api/permiso/responder', { method: 'POST', body: { id, decision: allow ? 'allow' : 'deny' } })
        .then((r) => res(null, { ok: r.status === 200 && r.body && r.body.ok === true, code: r.status }))
        .catch(() => res(null, { ok: false, code: 0 }))
    }
    // Gym: today's routine and the rest of the cycle (KeepStrong through the PC).
    if (m === 'gym_hoy') {
      return call('/api/gym/hoy' + (req.params && req.params.fresh ? '?fresca=1' : ''), { timeout: 20000 })
        .then((r) => res(null, r.status === 200 ? r.body : { ok: false, error: r.status === 403 ? 'token' : 'pc' }))
        .catch((e) => res(null, { ok: false, error: e.message === 'sin_pc' ? 'sin_pc' : 'offline' }))
    }
    // Gym: a finished session, saved on the PC (gym/stats/reloj_sesiones.json).
    if (m === 'gym_sesion') {
      return call('/api/gym/sesion', { method: 'POST', body: req.params })
        .then((r) => res(null, { ok: r.status === 200 && r.body && r.body.ok === true }))
        .catch(() => res(null, { ok: false }))
    }
    res({ code: 1, message: 'método desconocido' })
  },
}))
