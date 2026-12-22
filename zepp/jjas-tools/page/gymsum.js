// Gym: a finished session to copy by hand into KeepStrong (its API can't save strength workouts).
// What changed from the plan is in amber; the rest says «igual al plan».
import { BasePage } from '@zeppos/zml/base-page'
import { back } from '@zos/router'
import { makeScreen, C } from '../utils/ui'
import { store } from '../utils/store'
import { fmtSpan, fmtDay } from '../utils/gym'
import { markCopied, sendPending } from '../utils/gymwatch'

Page(BasePage({
  onInit(params) { this.id = Number(params) || 0 },
  build() {
    const s = makeScreen()
    const x = store.gymCopy().find((y) => y.id === this.id)
    if (!x) { back(); return }
    s.title(x.nombre || 'Sesión')
    s.note(`${fmtDay(x.dia)} · ${fmtSpan(x.s, x.e)}`)
    x.lines.forEach((l) => {
      const detail = (l.cambio ? (l.hecho === 'no hecho' ? '' : `plan: ${l.plan}`) : 'igual al plan') + (l.original ? `\nen KeepStrong: ${l.original}` : '')
      s.stripe(l.cambio ? C.warn : C.primary, `${l.nombre}: ${l.hecho}`, detail)
    })
    s.card('Copiado ✓', 'Mantén presionado: ya lo pasé a KeepStrong', { bg: C.primary, fg: C.onPrimary, subFg: C.onPrimary,
      onLong: () => { markCopied(x.id); back() } })
    s.note(x.sent ? 'Guardada en la PC ✓' : 'Se guardará en la PC cuando haya conexión')
    s.end()
    if (!x.sent) sendPending(this)
  },
}))
