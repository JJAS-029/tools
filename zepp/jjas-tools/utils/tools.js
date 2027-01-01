// Las herramientas del menú y su orden (lo elige el usuario en «Ordenar»). Lógica pura, probada con node.

export const TOOLS = [
  { id: 'metro', name: 'Metro CDMX', sub: 'Rutas, viaje y Tarjeta MI', url: 'page/metro' },
  { id: 'koala', name: 'Koala y agentes', sub: 'Estado y permisos', url: 'page/koala' },
  { id: 'gym', name: 'Gym', sub: 'Rutina y descansos', url: 'page/gym' },
  { id: 'bike', name: 'Bici', sub: 'Pila y rodadas', url: 'page/bike' },
  { id: 'voice', name: 'Notas de voz', sub: 'WhatsApp en tus audífonos', url: 'page/voice' },
  { id: 'places', name: 'Lugares', sub: 'Dónde dejé la bici', url: 'page/places' },
  { id: 'spend', name: 'Gastos hoy', sub: 'Cuánto puedes gastar y anotar', url: 'page/spend' },
]

/** El orden guardado, sin ids viejos y con las herramientas nuevas al final. */
export function ordered(saved) {
  const ids = (Array.isArray(saved) ? saved : []).filter((id, i, a) => TOOLS.some((t) => t.id === id) && a.indexOf(id) === i)
  TOOLS.forEach((t) => { if (ids.indexOf(t.id) < 0) ids.push(t.id) })
  return ids.map((id) => TOOLS.find((t) => t.id === id))
}

/** Mueve una herramienta un lugar (dir −1 sube, +1 baja). Devuelve la lista de ids. */
export function move(saved, id, dir) {
  const ids = ordered(saved).map((t) => t.id)
  const i = ids.indexOf(id)
  const j = i + dir
  if (i < 0 || j < 0 || j >= ids.length) return ids
  ids[i] = ids[j]
  ids[j] = id
  return ids
}
