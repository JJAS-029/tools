// Lugares: dónde dejaste la bici, el carro… Toca uno sin guardar para guardarlo donde estás; toca uno
// guardado para que la flecha te lleve. Mantener presionado uno guardado lo cambia a donde estás.
// El GPS se prende solo mientras ves esta pantalla.
import { push } from '@zos/router'
import { makeScreen, C, toast, buzz } from '../utils/ui'
import { store } from '../utils/store'
import { placesList, savePlace, isSaved, distM, bearing, cardLong, fmtDist, fmtSince } from '../utils/places'
import { startGps } from '../utils/gps'

Page({
  build() {
    this.s = makeScreen()
    this.fix = null
    this.draw()
    this.start()
  },
  onResume() { if (this.s) { this.draw(); this.start() } },
  onPause() { this.stop() },
  onDestroy() { this.stop() },

  start() {
    if (this.stopGps) return
    this.stopGps = startGps((fix) => {
      const had = !!this.fix
      this.fix = fix
      if (had !== !!fix) this.draw() // solo al encontrar o perder señal (la lista no salta a cada paso)
    })
  },
  stop() { if (this.stopGps) { this.stopGps(); this.stopGps = null } },

  saveHere(p) {
    if (!this.fix) { toast('Aún sin GPS: sal a cielo abierto un momento'); return }
    store.setPlaces(savePlace(placesList(store.places()), p.id, this.fix.lat, this.fix.lon, Date.now()))
    buzz()
    toast(`${p.name}: guardado aquí`)
    this.draw()
  },

  draw() {
    const s = this.s
    s.clear()
    s.title('Lugares')
    s.note(this.fix ? 'GPS listo' : 'Buscando GPS… (mejor a cielo abierto)')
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
        onLong: () => this.saveHere(p),
      })
    })
    s.note('Mantén uno guardado para cambiarlo a donde estás')
    s.end()
  },
})
