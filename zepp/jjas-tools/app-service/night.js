// Despierta una vez al día (21:30, alarma diaria que sobrevive reinicios): revisa si la pila llega a
// mañana y avisa; y vuelve a arrancar el servicio que anota las cargas si el reloj se reinició.
// Hace eso y se cierra.
import { Battery } from '@zos/sensor'
import { LocalStorage } from '@zos/storage'
import { notify } from '@zos/notification'
import { start, getAllAppServices, exit } from '@zos/app-service'
import { chargeStep, nightWarn } from '../utils/charge'

const ls = new LocalStorage()

AppService({
  onInit() {
    try {
      const before = (() => { try { return JSON.parse(ls.getItem('charge') || 'null') } catch (e) { return null } })()
      const lv = new Battery().getCurrent()
      const now = Date.now()
      const st = chargeStep(before, lv, now)
      const day = nightWarn(st, lv, now)
      if (day) {
        st.warned = day
        try { notify({ title: 'Carga el reloj', content: `Va en ${lv} %: no llega a mañana en la noche`, actions: [], vibrate: 5 }) } catch (e) { /* sin avisos */ }
      }
      if (JSON.stringify(st) !== JSON.stringify(before)) ls.setItem('charge', JSON.stringify(st))
      const running = (getAllAppServices() || []).some((s) => String(s).indexOf('app-service/battery') >= 0)
      if (!running) start({ file: 'app-service/battery', reload: true, complete_func: () => {} })
    } catch (e) { /* nada */ }
    try { exit() } catch (e) { /* ya cerrado */ }
  },
})
