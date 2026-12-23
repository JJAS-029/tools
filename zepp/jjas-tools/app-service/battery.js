// Servicio de fondo de JJAS Tools: anota cuándo cargas el reloj. Solo despierta cuando la pila
// cambia 1 % (el sistema avisa); no lee nada más ni usa la red. Lo arranca el menú la primera vez.
import { Battery } from '@zos/sensor'
import { LocalStorage } from '@zos/storage'
import { chargeStep } from '../utils/charge'

const ls = new LocalStorage()
const read = () => { try { return JSON.parse(ls.getItem('charge') || 'null') } catch (e) { return null } }

AppService({
  onInit() {
    this.b = new Battery()
    this.f = () => {
      const before = read()
      const st = chargeStep(before, this.b.getCurrent(), Date.now())
      if (JSON.stringify(st) !== JSON.stringify(before)) ls.setItem('charge', JSON.stringify(st))
    }
    this.b.onChange(this.f)
    this.f()
  },
  onDestroy() { try { this.b.offChange(this.f) } catch (e) { /* ya parado */ } },
})
