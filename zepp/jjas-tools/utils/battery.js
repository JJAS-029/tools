// La pila del reloj en el menú: arranca (una vez) el servicio que anota las cargas y arma el texto.
import { Battery } from '@zos/sensor'
import { start as startService, getAllAppServices } from '@zos/app-service'
import { queryPermission, requestPermission } from '@zos/app'
import { store } from './store'
import { chargeStep, chargeInfo, fmtSpan } from './charge'

const FILE = 'app-service/battery'
const PERM = ['device:os.bg_service']

/** Arranca el servicio si no corre (pide el permiso la primera vez). */
export function ensureService() {
  try {
    const running = (getAllAppServices() || []).some((s) => String(s).indexOf(FILE) >= 0)
    if (running) return
    const go = () => { try { startService({ file: FILE, reload: true, complete_func: () => {} }) } catch (e) { /* sin servicios */ } }
    const [p] = queryPermission({ permissions: PERM }) || [0]
    if (p === 2) go()
    else requestPermission({ permissions: PERM, callback: ([r]) => { if (r === 2) go() } })
  } catch (e) { /* API no disponible */ }
}

/** Dos renglones para el menú (también anota el nivel de ahora, por si el servicio no corrió). */
export function batteryLines() {
  let lv = -1
  try { lv = new Battery().getCurrent() } catch (e) { return null }
  const now = Date.now()
  const st = chargeStep(store.charge(), lv, now)
  store.setCharge(st)
  const i = chargeInfo(st, lv, now)
  const big = i.charging ? `Reloj ${lv} % · cargando` : i.since ? `Reloj ${lv} % · cargado hace ${fmtSpan(i.since)}` : `Reloj ${lv} %`
  const parts = []
  if (!i.charging && i.leftMs) parts.push(`A este ritmo, ~${fmtSpan(i.leftMs)} más`)
  if (i.prev) parts.push(`La carga pasada duró ${fmtSpan(i.prev.ms)} (${i.prev.fromLv}→${i.prev.toLv} %)`)
  if (!i.since && !i.prev) parts.push('Se anota sola la próxima vez que lo cargues')
  return { lv, big, small: parts.join('\n') }
}
