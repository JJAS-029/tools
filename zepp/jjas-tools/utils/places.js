// Lugares: dónde dejaste la bici (u otra cosa) y hacia dónde caminar. Lógica pura, probada con node;
// la misma cuenta que tenía el Galaxy (GeoCalc.kt): distancia en línea recta, rumbo y «al noreste».

export const ARRIVED_M = 40

const RAD = Math.PI / 180
const EARTH_M = 6371000
const CARD_SHORT = ['N', 'NE', 'E', 'SE', 'S', 'SO', 'O', 'NO']
const CARD_LONG = ['al norte', 'al noreste', 'al este', 'al sureste', 'al sur', 'al suroeste', 'al oeste', 'al noroeste']

export const DEFAULT_PLACES = [
  { id: 'bike', name: 'Bici' },
  { id: 'car', name: 'Carro' },
  { id: 'koala', name: 'Casa Koala' },
  { id: 'work', name: 'Trabajo' },
  { id: 'park', name: 'Parquímetro' },
]

/** Los lugares guardados, con los de fábrica que falten (sin coordenadas). */
export function placesList(saved) {
  const list = Array.isArray(saved) ? saved.filter((p) => p && p.id) : []
  DEFAULT_PLACES.forEach((d) => { if (!list.some((p) => p.id === d.id)) list.push(Object.assign({}, d)) })
  return list
}

/** Guarda la posición de un lugar. */
export function savePlace(list, id, lat, lon, now) {
  return list.map((p) => (p.id === id ? Object.assign({}, p, { lat, lon, ts: now }) : p))
}

/** Lo olvida (vuelve a «sin guardar»). */
export function clearPlace(list, id) {
  return list.map((p) => (p.id === id ? { id: p.id, name: p.name } : p))
}

export const isSaved = (p) => !!p && typeof p.lat === 'number' && typeof p.lon === 'number'

/** Metros en línea recta (Haversine). */
export function distM(lat1, lon1, lat2, lon2) {
  const dLat = (lat2 - lat1) * RAD
  const dLon = (lon2 - lon1) * RAD
  const a = Math.sin(dLat / 2) ** 2 + Math.cos(lat1 * RAD) * Math.cos(lat2 * RAD) * Math.sin(dLon / 2) ** 2
  return 2 * EARTH_M * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
}

/** Rumbo inicial en grados [0, 360) del punto 1 al 2 (0 = norte, 90 = este). */
export function bearing(lat1, lon1, lat2, lon2) {
  const f1 = lat1 * RAD
  const f2 = lat2 * RAD
  const dl = (lon2 - lon1) * RAD
  const y = Math.sin(dl) * Math.cos(f2)
  const x = Math.cos(f1) * Math.sin(f2) - Math.sin(f1) * Math.cos(f2) * Math.cos(dl)
  return Math.round((Math.atan2(y, x) / RAD + 360) % 360) % 360
}

const octant = (deg) => Math.round((((deg % 360) + 360) % 360) / 45) % 8
export const cardShort = (deg) => CARD_SHORT[octant(deg)]
export const cardLong = (deg) => CARD_LONG[octant(deg)]

/** Hacia dónde apunta la flecha: el rumbo menos hacia dónde ve el reloj (−180..180). */
export function turn(bearingDeg, headingDeg) {
  let d = (bearingDeg - headingDeg) % 360
  if (d > 180) d -= 360
  if (d < -180) d += 360
  return d
}

/** "350 m", "1.2 km", "15 km". */
export function fmtDist(m) {
  m = Math.max(0, m)
  if (m < 1000) return `${Math.round(m)} m`
  const km = m / 1000
  if (km < 10) return `${Math.round(km * 10) / 10} km`
  return `${Math.round(km)} km`
}

/** "hace 5 min", "hace 3 h", "hace 2 días". */
export function fmtSince(ms) {
  const m = Math.floor(ms / 60000)
  if (m < 1) return 'hace un momento'
  if (m < 60) return `hace ${m} min`
  const h = Math.floor(m / 60)
  if (h < 24) return `hace ${h} h`
  const d = Math.floor(h / 24)
  return `hace ${d} ${d === 1 ? 'día' : 'días'}`
}
