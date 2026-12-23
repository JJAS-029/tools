// Servicio de fondo de JJAS Tools: anota cuándo cargas el reloj y, de 21 a 23 h, avisa una vez si
// la pila no llega a mañana. Solo despierta cuando la pila cambia 1 % (lo avisa el sistema);
// no lee nada más ni usa la red. Lo arranca el menú la primera vez.
import { Battery } from '@zos/sensor'
import { LocalStorage } from '@zos/storage'
import { notify } from '@zos/notification'
import { chargeStep, nightWarn } from '../utils/charge'

const ls = new LocalStorage()
const read = () => { try { return JSON.parse(ls.getItem('charge') || 'null') } catch (e) { return null } }

AppService({
  onInit() {
    this.b = new Battery()
    this.f = () => {
      const before = read()
      const lv = this.b.getCurrent()
      const now = Date.now()
      const st = chargeStep(before, lv, now)
      const day = nightWarn(st, lv, now)
      if (day) {
        st.warned = day
        try { notify({ title: 'Carga el reloj', content: `Va en ${lv} %: no llega a mañana en la noche`, actions: [], vibrate: 5 }) } catch (e) { /* sin avisos */ }
      }
      if (JSON.stringify(st) !== JSON.stringify(before)) ls.setItem('charge', JSON.stringify(st))
    }
    this.b.onChange(this.f)
    this.f()
  },
  onDestroy() { try { this.b.offChange(this.f) } catch (e) { /* ya parado */ } },
})
