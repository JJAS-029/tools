// CDMX Metro offline: routes, the trip's stops and the Tarjeta MI. Pure JS (no Zepp imports),
// tested with `node --test test/` on the PC. Same rules as the Galaxy version (MetroData.kt).
import { LINES } from './lines.js'

export { LINES }
export const MIN_PER_STOP = 2
export const MIN_PER_TRANSFER = 4
const TRANSFER_WEIGHT = 3 // a transfer "costs" like 3 stations (fewer changes wins ties)

export const line = (id) => LINES.find((l) => l.id === id) || null
export const ALL_STATIONS = [...new Set(LINES.flatMap((l) => l.s))]
export const transfersAt = (st, except) => LINES.filter((l) => l.id !== except && l.s.includes(st)).map((l) => l.id)

/** Shortest route (Dijkstra over line|station). null = same or unknown station. */
export function findRoute(from, to) {
  if (from === to || !ALL_STATIONS.includes(from) || !ALL_STATIONS.includes(to)) return null
  const key = (l, s) => l + '|' + s
  const dist = {}
  const prev = {}
  const queue = []
  for (const l of LINES) if (l.s.includes(from)) { dist[key(l.id, from)] = 0; queue.push([0, l.id, from]) }
  let end = null
  while (queue.length) {
    queue.sort((a, b) => a[0] - b[0])
    const [d, lid, st] = queue.shift()
    if (d > dist[key(lid, st)]) continue
    if (st === to) { end = key(lid, st); break }
    const ln = line(lid)
    const i = ln.s.indexOf(st)
    const next = []
    if (i > 0) next.push([lid, ln.s[i - 1], 1])
    if (i < ln.s.length - 1) next.push([lid, ln.s[i + 1], 1])
    for (const t of transfersAt(st, lid)) next.push([t, st, TRANSFER_WEIGHT])
    for (const [nl, ns, w] of next) {
      const k = key(nl, ns)
      if (dist[k] === undefined || d + w < dist[k]) { dist[k] = d + w; prev[k] = key(lid, st); queue.push([d + w, nl, ns]) }
    }
  }
  if (!end) return null
  const path = []
  for (let p = end; p; p = prev[p]) { const [l, ...rest] = p.split('|'); path.unshift({ line: l, st: rest.join('|') }) }
  const legs = []
  for (const step of path) {
    const last = legs[legs.length - 1]
    if (!last || last.line !== step.line) legs.push({ line: step.line, from: step.st, to: step.st, stops: 0 })
    else { last.to = step.st; last.stops++ }
  }
  const real = legs.filter((l) => l.stops > 0).map((l) => {
    const s = line(l.line).s
    return { ...l, toward: s.indexOf(l.to) > s.indexOf(l.from) ? s[s.length - 1] : s[0] }
  })
  const stops = real.reduce((a, l) => a + l.stops, 0)
  const transfers = Math.max(0, real.length - 1)
  return { legs: real, from, to, stops, transfers, minutes: stops * MIN_PER_STOP + transfers * MIN_PER_TRANSFER }
}

/** The stations you pass, in order, after the first one (what «Llegué a la siguiente» walks). */
export function stopsOf(r) {
  const out = []
  r.legs.forEach((leg, li) => {
    const s = line(leg.line).s
    const a = s.indexOf(leg.from)
    const b = s.indexOf(leg.to)
    const seq = b > a ? s.slice(a + 1, b + 1) : s.slice(b, a).reverse()
    seq.forEach((st, i) => out.push({ station: st, line: leg.line, transferHere: i === seq.length - 1 && li < r.legs.length - 1 }))
  })
  return out
}

/** The leg you're on after passing [pos] stations («Línea 1 · dir. Observatorio»). */
export function legAt(r, pos) {
  let acc = 0
  for (const l of r.legs) { acc += l.stops; if (pos < acc) return l }
  return r.legs[r.legs.length - 1]
}

/** Minutes until the alert (the station before yours), from [pos]. null = no alert (1 or 0 left). */
export function alertMinutes(r, pos) {
  const stops = stopsOf(r)
  const left = stops.length - pos
  if (left <= 1) return null
  const transfers = stops.slice(pos, stops.length - 1).filter((s) => s.transferHere).length
  return (left - 1) * MIN_PER_STOP + transfers * MIN_PER_TRANSFER
}

// ---------- Tarjeta MI (cents: the card itself counts in cents) ----------
export const FARES = { metro: { label: 'Metro', cents: 500 }, metrobus: { label: 'Metrobús', cents: 600 } }
export const canPay = (bal, fare = FARES.metro) => bal >= fare.cents
export const tripsLeft = (bal, fare = FARES.metro) => Math.max(0, Math.floor(bal / fare.cents))
export const money = (c) => '$' + Math.floor(c / 100) + '.' + String(Math.abs(c % 100)).padStart(2, '0')
export const crossedLow = (before, after) => tripsLeft(before) >= 2 && tripsLeft(after) < 2
export const plural = (n, one, many) => n + ' ' + (n === 1 ? one : many)

/** Text color readable on a line color: black on light lines, white on dark ones. */
export function onColor(rgb) {
  const r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255
  return 0.2126 * r + 0.7152 * g + 0.0722 * b > 125 ? 0x000000 : 0xffffff
}
