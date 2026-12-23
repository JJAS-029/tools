// Cuándo cargaste el reloj y cuánto duró: lógica pura (probada con node). El servicio de fondo
// (app-service/battery.js) llama chargeStep con cada cambio de 1 % de la pila.
// Estado: { last:{lv,ts}, charging, top:{lv,ts}, unplug:{lv,ts}, cycles:[{from,to,fromLv,toLv}] }

const H = 3600000
const D = 24 * H

export function chargeStep(prev, lv, now) {
  const st = prev ? Object.assign({}, prev) : { last: null, charging: false, top: null, unplug: null, cycles: [] }
  if (typeof lv !== 'number' || lv < 0 || lv > 100) return st
  const last = st.last
  if (!last) { st.last = { lv, ts: now }; return st }
  if (lv > last.lv) {
    if (!st.charging) {
      st.charging = true
      // Se cierra la vuelta anterior: de la última carga hasta ahora
      if (st.unplug) st.cycles = (st.cycles || []).concat([{ from: st.unplug.ts, to: now, fromLv: st.unplug.lv, toLv: last.lv }]).slice(-5)
    }
    st.top = { lv, ts: now }
  } else if (lv < last.lv && st.charging) {
    // Empezó a bajar: lo desconectaste cuando llegó al máximo
    st.charging = false
    st.unplug = st.top || { lv: last.lv, ts: last.ts }
    st.top = null
  }
  if (lv !== last.lv) st.last = { lv, ts: now }
  return st
}

/** Lo que se muestra: desde cuándo, cuánto lleva, cuánto le queda a este ritmo y cuánto duró la vez pasada. */
export function chargeInfo(st, lv, now) {
  const out = { charging: !!(st && st.charging), since: 0, used: 0, leftMs: 0, prev: null }
  if (!st) return out
  if (st.unplug) {
    out.since = now - st.unplug.ts
    out.used = Math.max(0, st.unplug.lv - lv)
    if (out.used >= 3 && out.since >= 2 * H) out.leftMs = Math.round((lv / out.used) * out.since)
  }
  const c = st.cycles && st.cycles[st.cycles.length - 1]
  if (c) out.prev = { ms: c.to - c.from, used: Math.max(0, c.fromLv - c.toLv), fromLv: c.fromLv, toLv: c.toLv }
  return out
}

/** "3 h", "1 d 14 h", "5 d". */
export function fmtSpan(ms) {
  const h = Math.floor(ms / H)
  if (h < 1) return `${Math.max(1, Math.round(ms / 60000))} min`
  if (h < 24) return `${h} h`
  const d = Math.floor(ms / D)
  const r = Math.floor((ms - d * D) / H)
  return d >= 4 || !r ? `${d} d` : `${d} d ${r} h`
}
