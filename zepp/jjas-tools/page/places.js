// Lugares: dónde dejaste la bici, el carro… Toca uno sin guardar para guardarlo donde estás; toca uno
// guardado para que la flecha te lleve. Mantener presionado uno guardado lo cambia a donde estás.
// El GPS se prende solo mientras ves esta pantalla.
import { BasePage } from '@zeppos/zml/base-page'
import { push } from '@zos/router'
import { makeScreen, C, toast, buzz } from '../utils/ui'
import { store } from '../utils/store'
import { placesList, savePlace, isSaved, distM, bearing, cardLong, fmtDist, fmtSince } from '../utils/places'
import { startGps } from '../utils/gps'
import { sendPlaces, retryPlaces } from '../utils/phone'

Page(BasePage({
  build() {
    this.s = makeScreen()
    this.fix = null
    this.draw()
    this.start()
    retryPlaces(this)
  },
  onResume() { if (this.s) { this.draw(); this.start() } },
  onPause() { this.stop() },
  onDestroy() { this.stop(); if (this.s) this.s.clear() },

  start() {
    if (this.stopGps) return
    // Máximo 90 s (adentro el GPS gasta mucho buscando); tocar un lugar sin guardar lo vuelve a prender
    if (this.gpsTimer) clearTimeout(this.gpsTimer)
    this.gpsTimer = setTimeout(() => { this.gpsTimer = null; this.stop(); this.fix = null; this.off = true; this.draw() }, 90000)
    this.off = false
    this.stopGps = startGps((fix) => {
      const had = !!this.fix
      this.fix = fix
      if (had !== !!fix) this.draw() // solo al encontrar o perder señal (la lista no salta a cada paso)
    })
  },
  stop() {
    if (this.gpsTimer) { clearTimeout(this.gpsTimer); this.gpsTimer = null }
    if (this.stopGps) { this.stopGps(); this.stopGps = null }
  },

  saveHere(p) {
    if (!this.fix) {
      if (!this.stopGps) { this.start(); this.draw() }
      toast('Aún sin GPS: sal a cielo abierto un momento')
      return
    }
    store.setPlaces(savePlace(placesList(store.places()), p.id, this.fix.lat, this.fix.lon, Date.now()))
    buzz()
    toast(`${p.name}: guardado aquí`)
    sendPlaces(this) // para verlo en el mapa del teléfono
    this.draw()
  },

  draw() {
    const s = this.s
    s.clear()
    s.title('Lugares')
    s.note(this.fix ? 'GPS listo' : this.off ? 'GPS apagado para ahorrar pila · toca un lugar para buscar otra vez' : 'Buscando GPS… (mejor a cielo abierto)')
    const now = Date.now()
    placesList(store.places()).forEach((p) => {
      if (!isSaved(p)) {
        s.card(p.name, 'Toca para guardarlo aquí', { bg: C.variant, onClick: () => this.saveHere(p) })
        return
      }
      const where = this.fix
        ? `${fmtDist(distM(this.fix.lat, this.fix.lon, p.lat, p.lon))} ${cardLong(bearing(this.fix.lat, this.fix.lon, p.lat, p.lon))}`
        : `Guardado ${fmtSince(now - (p.ts || now))}`
      s.card(p.name, where, {
        bg: p.id === 'bike' ? C.primary : C.tonal, fg: p.id === 'bike' ? C.onPrimary : C.text, subFg: p.id === 'bike' ? C.onPrimary : C.dim,
        onClick: () => push({ url: 'page/place', params: p.id }),
      })
    })
    s.note('Para cambiar uno guardado: ábrelo y mantén «Actualizar aquí»')
    s.end()
  },
}))
