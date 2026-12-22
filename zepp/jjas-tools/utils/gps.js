// GPS y brújula del Bip Max para Lugares. Solo se prenden mientras la pantalla de Lugares está abierta
// (cada página llama stop() al pausarse o cerrarse): el GPS es lo que más batería gasta del reloj.
import { Geolocation, Compass, FREQ_MODE_LOW } from '@zos/sensor'

/** Avisa cb({lat, lon}) con cada posición, o cb(null) mientras no hay señal. Devuelve stop(). */
export function startGps(cb) {
  let g
  try { g = new Geolocation() } catch (e) { cb(null); return () => {} }
  const f = () => {
    try {
      if (g.getStatus() !== 'A') { cb(null); return }
      const lat = Number(g.getLatitude())
      const lon = Number(g.getLongitude())
      cb(isFinite(lat) && isFinite(lon) && (lat || lon) ? { lat, lon } : null)
    } catch (e) { cb(null) }
  }
  g.onChange(f)
  g.start()
  f()
  return () => { try { g.offChange(f); g.stop() } catch (e) { /* ya parado */ } }
}

/** Avisa cb(grados) hacia dónde ve el reloj (0 = norte), o cb(null) si falta calibrar. Devuelve stop(). */
export function startCompass(cb) {
  let c
  try { c = new Compass() } catch (e) { cb(null); return () => {} }
  const f = () => {
    try {
      const a = c.getDirectionAngle()
      cb(c.getStatus() && typeof a === 'number' ? a : null)
    } catch (e) { cb(null) }
  }
  try { if (FREQ_MODE_LOW !== undefined) c.setFreqMode(FREQ_MODE_LOW) } catch (e) { /* API vieja */ }
  c.onChange(f)
  c.start()
  f()
  return () => { try { c.offChange(f); c.stop() } catch (e) { /* ya parado */ } }
}
