// Tarjeta MI: the balance read by the phone (NFC), manual charges, undo and quick recharges.
import { BasePage } from '@zeppos/zml/base-page'
import { makeScreen, C, toast, buzz } from '../utils/ui'
import { store } from '../utils/store'
import { money, tripsLeft, plural, canPay, FARES } from '../utils/metro'
import { refreshBalance, charge, undoCharge, recharge } from '../utils/trip'

function ago(ts) {
  const m = Math.floor((Date.now() - ts) / 60000)
  if (m < 1) return 'ahora'
  if (m < 60) return `hace ${m} min`
  if (m < 1440) return `hace ${Math.floor(m / 60)} h`
  return `hace ${Math.floor(m / 1440)} días`
}

Page(BasePage({
  build() {
    this.s = makeScreen()
    this.draw()
    refreshBalance(this).then((res) => { if (res === 'changed') { this.draw(); toast('Saldo de tu tarjeta actualizado') } })
  },
  onResume() { if (this.s) this.draw() },
  onDestroy() { this.dead = true },
  draw() {
    if (this.dead) return // una respuesta que llega después de salir
    const s = this.s
    s.clear()
    s.title('Tarjeta MI')
    const c = store.card()
    if (c.cents < 0) s.info('Sin saldo', 'En el teléfono abre Al Día y acerca la tarjeta')
    else s.info(money(c.cents), `${plural(tripsLeft(c.cents), 'viaje', 'viajes')} de Metro · ` + (c.ts ? `leída ${ago(c.ts)}` : 'escrito a mano'))
    s.card(this.asking ? 'Actualizando…' : 'Actualizar desde el teléfono', 'Tras acercar la tarjeta al teléfono', { onClick: () => {
      if (this.asking) return
      buzz(); this.asking = true; this.draw()
      refreshBalance(this, true).then((res) => {
        this.asking = false
        toast(res === 'changed' ? 'Saldo actualizado' : res === 'offline' ? 'Abre Al Día en el teléfono' : 'Sin lectura nueva: acerca la tarjeta al teléfono')
        this.draw()
      })
    } })
    if (c.cents >= 0) {
      const pay = (f) => {
        if (!canPay(store.card().cents, f)) { toast(`Saldo insuficiente para ${f.label}`); return }
        if (charge(f) === 'low') toast('Te alcanza para menos de 2 viajes: recarga')
        buzz(); this.draw()
      }
      s.card(`Cobrar Metro −${money(FARES.metro.cents)}`, null, { onClick: () => pay(FARES.metro) })
      s.card(`Cobrar Metrobús −${money(FARES.metrobus.cents)}`, null, { onClick: () => pay(FARES.metrobus) })
      if (c.lastCharge) {
        s.card(c.lastCharge > 0 ? 'Deshacer último cobro' : 'Deshacer última recarga', `${c.lastCharge > 0 ? '+' : '−'}${money(Math.abs(c.lastCharge))}`,
          { bg: C.variant, onClick: () => { undoCharge(); buzz(); this.draw() } })
      }
    }
    s.note('Recargué')
    ;[2000, 5000, 10000].forEach((v) => s.card(`+${money(v)}`, null, { bg: C.variant, onClick: () => {
      recharge(v); buzz(); toast(`Saldo: ${money(store.card().cents)}`); this.draw()
    } }))
    s.note('El saldo real: abre Al Día en el teléfono y acerca la tarjeta; el reloj lo toma en los siguientes 30 min')
    s.end()
  },
}))
