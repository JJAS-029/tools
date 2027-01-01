// La pila de la bici eléctrica: lógica pura (probada con node), igual a BattCalc.kt del Galaxy.
// Bike: { rangeKm, chargeTs, trips: [{km, ts}] desde la última carga, uses: [{n, km}], avgDaily, totalTrips, odoKm }

export const DAY = 86400000
export const MAX_TRIPS = 10
export const MIN_RIDE_KM = 0.2
export const CHARGE_WARN_PCT = 25

/** Ida y regreso difieren (calles de un sentido): medidas con Samsung Health el 2026-12-03. */
export const DEFAULT_USES = [
  { n: 'Ida al trabajo', km: 6.0 }, { n: 'Regreso del trabajo', km: 6.4 }, { n: 'Casa Koala', km: 6.0 }, { n: 'Mandados', km: 3.0 },
]

export const newBike = () => ({ rangeKm: 50, chargeTs: 0, trips: [], uses: DEFAULT_USES.slice(), avgDaily: 0, totalTrips: 0, odoKm: -1 })

export const round1 = (x) => Math.round(x * 10) / 10
const sum = (trips) => trips.reduce((a, t) => a + t.km, 0)

export const bikeOdo = (b) => (b.odoKm >= 0 ? b.odoKm : round1(sum(b.trips)))

export function bikeState(b, now) {
  const used = sum(b.trips)
  const remaining = Math.max(0, b.rangeKm - used)
  const pct = b.rangeKm > 0 ? Math.round((remaining / b.rangeKm) * 100) : 0
  const days = b.chargeTs > 0 ? (now - b.chargeTs) / DAY : 0
  const daily = days >= 1 && used > 0 ? used / days : b.avgDaily > 0 ? b.avgDaily : 0
  return {
    charged: b.chargeTs > 0,
    used: round1(used),
    remaining: round1(remaining),
    pct,
    daily: round1(daily),
    etaTs: daily > 0 && remaining > 0 ? now + Math.round((remaining / daily) * DAY) : 0,
    sinceMs: b.chargeTs > 0 ? now - b.chargeTs : 0,
    left: b.uses.map((u) => (u.km > 0 ? Math.floor(remaining / u.km + 1e-9) : 0)),
  }
}

/** Carga al 100 %: aprende el promedio diario de la carga que termina. */
export function bikeCharge(b, now) {
  const s = bikeState(b, now)
  const days = b.chargeTs > 0 ? (now - b.chargeTs) / DAY : 0
  let avg = b.avgDaily
  if (days >= 1 && s.used > 0) {
    const cycle = s.used / days
    avg = avg > 0 ? round1(avg * 0.5 + cycle * 0.5) : round1(cycle)
  }
  // Las rodadas que terminaron antes de esta carga ya no cuentan para esta pila
  return Object.assign({}, b, { chargeTs: now, trips: [], avgDaily: avg, importFrom: Math.max(b.importFrom || 0, now) })
}

export function bikeAddKm(b, km, now, manual) {
  if (km < MIN_RIDE_KM) return b
  const trip = { km: round1(km), ts: now }
  if (manual) trip.m = 1 // tocado a mano: si luego llega la rodada real, la reemplaza
  const trips = b.trips.concat([trip])
  if (trips.length > MAX_TRIPS) {
    const a = trips.shift()
    trips[0] = { km: round1(a.km + trips[0].km), ts: trips[0].ts }
  }
  return Object.assign({}, b, {
    chargeTs: b.chargeTs > 0 ? b.chargeTs : now, // el primer viaje supone que salió llena
    trips,
    totalTrips: b.totalTrips + 1,
    odoKm: round1(bikeOdo(b) + km),
  })
}

export const bikeAddTrip = (b, idx, now) => (b.uses[idx] ? bikeAddKm(b, b.uses[idx].km, now, true) : b)

/** Una rodada real y un viaje tocado a mano son el mismo si están a menos de 30 min. */
export const SAME_RIDE_MS = 30 * 60000

/** Este viaje la dejó en el aviso de carga (solo una vez: antes estaba arriba). */
export function bikeNeedsCharge(before, after, now) {
  if (!after.chargeTs) return false
  return bikeState(before, now).pct > CHARGE_WARN_PCT && bikeState(after, now).pct <= CHARGE_WARN_PCT
}

export function bikeUndo(b) {
  if (!b.trips.length) return b
  const last = b.trips[b.trips.length - 1]
  return Object.assign({}, b, {
    trips: b.trips.slice(0, -1),
    totalTrips: Math.max(0, b.totalTrips - 1),
    odoKm: round1(Math.max(0, bikeOdo(b) - last.km)),
  })
}

/**
 * Rodadas que Zepp guardó en Health Connect (las trae la app del teléfono): suma las nuevas con sus km
 * reales. Cada una cuenta una vez (ids vistos) y solo las que terminan después de activar esto
 * (importFrom) y de la última carga. Si ese viaje ya se tocó a mano (±30 min), la rodada real
 * reemplaza sus km en vez de contarlo dos veces.
 * Devuelve { bike, added: [km…], warn } (warn: alguna la dejó en el aviso de carga).
 */
export function importRides(b, rides, now) {
  let bike = Object.assign({}, b)
  if (!bike.importFrom) bike.importFrom = now
  const seen = (bike.seen || []).slice()
  const added = []
  let warn = false
  rides.slice().sort((x, y) => x.end - y.end).forEach((r) => {
    if (!r || !r.id || seen.indexOf(r.id) >= 0) return
    if (r.end < bike.importFrom || r.end < (bike.chargeTs || 0)) { seen.push(r.id); return }
    // Ya contada (una rodada importada queda con la hora en que terminó)
    if (bike.trips.some((t) => !t.m && t.ts === r.end)) { seen.push(r.id); return }
    // Sin km todavía (Zepp guarda la sesión antes que la distancia): no se marca vista, se vuelve a
    // revisar en la siguiente sincronización; después de 2 días ya no
    if (!(r.km >= MIN_RIDE_KM)) { if (now - r.end > 2 * DAY) seen.push(r.id); return }
    seen.push(r.id)
    const before = bike
    const start = r.start || r.end
    const idx = bike.trips.findIndex((t) => t.m && t.ts >= start - SAME_RIDE_MS && t.ts <= r.end + SAME_RIDE_MS)
    if (idx >= 0) {
      const trips = bike.trips.slice()
      const old = trips[idx]
      trips[idx] = { km: round1(r.km), ts: old.ts }
      bike = Object.assign({}, bike, { trips, odoKm: round1(Math.max(0, bikeOdo(bike) - old.km + r.km)) })
    } else bike = bikeAddKm(bike, r.km, r.end)
    if (bikeNeedsCharge(before, bike, now)) warn = true
    added.push(round1(r.km))
  })
  bike.seen = seen.slice(-40)
  return { bike, added, warn }
}

const DAYS = ['dom', 'lun', 'mar', 'mié', 'jue', 'vie', 'sáb']
const two = (n) => String(n).padStart(2, '0')

/** "hoy 18:00", "mañana 09:30", "jue 18:00" o "en 9 días". */
export function fmtWhen(ts, now) {
  if (!ts) return '--'
  const s = new Date(now); s.setHours(0, 0, 0, 0)
  const d = new Date(ts)
  const diff = Math.floor((ts - s.getTime()) / DAY)
  const hm = `${two(d.getHours())}:${two(d.getMinutes())}`
  if (diff <= 0) return `hoy ${hm}`
  if (diff === 1) return `mañana ${hm}`
  if (diff < 7) return `${DAYS[d.getDay()]} ${hm}`
  return `en ${diff} días`
}

/** "hace 3 h", "hace 2 días". */
export function fmtAgo(ms) {
  const h = Math.floor(ms / 3600000)
  if (h < 1) return 'hace un momento'
  if (h < 24) return `hace ${h} h`
  const d = Math.floor(h / 24)
  return `hace ${d} ${d === 1 ? 'día' : 'días'}`
}

/** "6.4" o "6". */
export const km = (x) => String(round1(x))

/**
 * Un cambio hecho en el teléfono (Al Día → Movilidad → Bici): {id, chargeTs?, rangeKm?, leftKm?}.
 * Cargada: empieza una pila nueva en esa hora. Autonomía: nueva. Km que le quedan: los viajes de esta
 * carga se cambian por uno solo con lo ya usado. Cada cambio se aplica una vez (editId).
 */
export function applyPhoneEdit(b, e) {
  if (!e || !e.id || b.editId === e.id) return b
  let bike = Object.assign({}, b)
  if (e.chargeTs > 0 && e.chargeTs !== bike.chargeTs) bike = bikeCharge(bike, e.chargeTs)
  if (e.rangeKm > 0) bike.rangeKm = e.rangeKm
  if (typeof e.leftKm === 'number' && e.leftKm >= 0) {
    const used = round1(Math.max(0, bike.rangeKm - e.leftKm))
    bike.trips = used > 0 ? [{ km: used, ts: e.id }] : []
    if (!(bike.chargeTs > 0)) bike.chargeTs = e.id
    bike.importFrom = Math.max(bike.importFrom || 0, e.id) // las rodadas de antes ya van en «lo que le queda»
  }
  bike.editId = e.id
  return bike
}
