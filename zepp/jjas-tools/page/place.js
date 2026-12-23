// Ir a un lugar: la flecha apunta hacia él (con la brújula, según hacia dónde ves el reloj), la distancia
// en línea recta y «al noreste». No hay mapa ni calles: es para encontrar la bici, no para navegar.
// GPS y brújula solo mientras esta pantalla está abierta; la pantalla se queda prendida 2 min.
import { BasePage } from '@zeppos/zml/base-page'
import { back } from '@zos/router'
import { setPageBrightTime, resetPageBrightTime } from '@zos/display'
import { makeScreen, C, toast, buzz, bigBuzz } from '../utils/ui'
import { store } from '../utils/store'
import { placesList, savePlace, clearPlace, isSaved, distM, bearing, cardLong, turn, fmtDist, fmtSince, ARRIVED_M } from '../utils/places'
import { startGps, startCompass } from '../utils/gps'
import { sendPlaces } from '../utils/phone'

Page(BasePage({
  onInit(params) { this.id = params },
  build() {
    this.s = makeScreen()
    this.fix = null
    this.heading = null
    this.arrived = false
    try { setPageBrightTime({ brightTime: 120000 }) } catch (e) { /* sin control de pantalla */ }
    this.draw()
    this.start()
  },
  onResume() { if (this.s) this.start() },
  onPause() { this.stop() },
  onDestroy() { this.stop(); try { resetPageBrightTime() } catch (e) { /* nada */ } if (this.s) this.s.clear() },

  place() { return placesList(store.places()).find((p) => p.id === this.id) },

  start() {
    const p = this.place()
    if (!p || !isSaved(p)) return // nada que buscar: sin sensores
    if (!this.stopGps) this.stopGps = startGps((fix) => { this.fix = fix; this.update() })
    if (!this.stopCompass) this.stopCompass = startCompass((h) => { this.heading = h; this.update() })
  },
  stop() {
    if (this.stopGps) { this.stopGps(); this.stopGps = null }
    if (this.stopCompass) { this.stopCompass(); this.stopCompass = null }
  },

  draw() {
    const s = this.s
    s.clear()
    const p = this.place()
    if (!p || !isSaved(p)) { s.title('Lugares'); s.info('Sin guardar', 'Regresa y tócalo para guardarlo'); s.end(); return }
    s.title(p.name)
    this.arrow = s.dial('arrow.png', 200)
    this.dist = s.live('Buscando GPS…', 40, C.text)
    this.dir = s.live('', 26, C.dim)
    s.note(`Guardado ${fmtSince(Date.now() - (p.ts || Date.now()))} · en línea recta, sin calles`)
    s.note('Si dice «norte arriba», calibra la brújula moviendo el reloj en forma de 8')
    s.card('Actualizar aquí', 'Mantén presionado: lo cambia a donde estás', { bg: C.variant, subFg: C.warn, onLong: () => {
      if (!this.fix) { toast('Aún sin GPS'); return }
      store.setPlaces(savePlace(placesList(store.places()), p.id, this.fix.lat, this.fix.lon, Date.now()))
      buzz(); toast('Guardado aquí'); sendPlaces(this); this.arrived = false; this.draw(); this.update()
    } })
    s.card('Olvidar', 'Mantén presionado', { bg: C.variant, subFg: C.error, onLong: () => {
      store.setPlaces(clearPlace(placesList(store.places()), p.id)); sendPlaces(this); toast(`${p.name}: olvidado`); back()
    } })
    s.end()
  },

  update() {
    const p = this.place()
    if (!p || !isSaved(p) || !this.arrow) return
    if (!this.fix) { this.arrow.src('arrow.png'); this.arrow.turn(0); this.dist('Buscando GPS…', C.text); this.dir('Sal a cielo abierto'); return }
    const d = distM(this.fix.lat, this.fix.lon, p.lat, p.lon)
    const b = bearing(this.fix.lat, this.fix.lon, p.lat, p.lon)
    if (d <= ARRIVED_M) {
      if (!this.arrived) { this.arrived = true; bigBuzz() }
      if (this.stopCompass) { this.stopCompass(); this.stopCompass = null } // ya no hace falta la brújula
      this.arrow.src('here.png')
      this.dist('¡Llegaste!', 0x6dd58c)
      this.dir(`A ${fmtDist(d)}: búscalo por aquí`)
      return
    }
    if (this.arrived && d > ARRIVED_M * 2) { this.arrived = false; this.start() }
    this.arrow.src('arrow.png')
    this.dist(fmtDist(d), C.text)
    if (this.heading === null) {
      // Sin brújula calibrada la flecha apunta con el norte arriba
      this.arrow.turn(b)
      this.dir(`${cardLong(b)} · norte arriba`)
    } else {
      this.arrow.turn(turn(b, this.heading))
      this.dir(cardLong(b))
    }
  },
}))
