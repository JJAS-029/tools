// Salida y puesta del sol calculadas (ecuación de NOAA), por si el reloj no da las del clima.
// Por omisión, la Ciudad de México. Minutos desde la medianoche, hora local.
const CDMX = { lat: 19.4326, lon: -99.1332 }
const rad = (d) => (d * Math.PI) / 180

export function solar(date, tzMinutes, where = CDMX) {
  const start = Date.UTC(date.getFullYear(), 0, 1)
  const n = Math.floor((Date.UTC(date.getFullYear(), date.getMonth(), date.getDate()) - start) / 86400000) + 1
  const g = ((2 * Math.PI) / 365) * (n - 1)
  const eq = 229.18 * (0.000075 + 0.001868 * Math.cos(g) - 0.032077 * Math.sin(g) - 0.014615 * Math.cos(2 * g) - 0.040849 * Math.sin(2 * g))
  const decl = 0.006918 - 0.399912 * Math.cos(g) + 0.070257 * Math.sin(g) - 0.006758 * Math.cos(2 * g) +
    0.000907 * Math.sin(2 * g) - 0.002697 * Math.cos(3 * g) + 0.00148 * Math.sin(3 * g)
  const lat = rad(where.lat)
  const cosH = Math.cos(rad(90.833)) / (Math.cos(lat) * Math.cos(decl)) - Math.tan(lat) * Math.tan(decl)
  const ha = (Math.acos(Math.max(-1, Math.min(1, cosH))) * 180) / Math.PI
  const fix = (m) => Math.round(((m % 1440) + 1440) % 1440)
  return {
    rise: fix(720 - 4 * (where.lon + ha) - eq + tzMinutes),
    set: fix(720 - 4 * (where.lon - ha) - eq + tzMinutes),
  }
}
