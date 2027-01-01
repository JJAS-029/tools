// Gastos hoy: cuánto puedes gastar todavía (lo calcula Al Día con tu límite diario) y anotar un gasto o un
// ingreso (efectivo) en tres toques: monto con el teclado → categoría → listo (en la cuenta que usaste la última vez).
// Solo letras que tiene la fuente del reloj: nada de ⌫ ✕ ← − (salen como cuadros).
import ui from '@zos/ui'
import { getDeviceInfo } from '@zos/device'
import { BasePage } from '@zeppos/zml/base-page'
import { makeScreen, C, toast, buzz } from '../utils/ui'
import { phoneRequest } from '../utils/phone'
import { store } from '../utils/store'
import { press, cents, money, summary } from '../utils/spend'

const URL = 'http://127.0.0.1:4790/gasto'
const { width: W, height: H } = getDeviceInfo()
const GREEN = 0x6dd58c
const TONE = { ok: GREEN, warn: C.warn, over: C.error, none: C.text }
const body = (r) => (typeof r.body === 'string' ? JSON.parse(r.body) : r.body)

Page(BasePage({
  build() {
    this.s = makeScreen()
    this.keys = [] // widgets del teclado (fuera de makeScreen: es una pantalla fija)
    this.st = store.spendLast()
    this.mode = 'home' // home | amount | cat | acc
    this.expr = ''
    this.draw()
    this.load()
  },
  onDestroy() { this.dead = true; this.clearKeys() },

  load() {
    this.error = null
    phoneRequest(this, { method: 'get', url: URL, timeout: 8000 })
      .then((r) => {
        const b = body(r)
        if (r.status !== 200 || !b || !b.ok) { this.error = 'sin_app'; return }
        this.st = b; this.fresh = true
        store.setSpendLast({ limit: b.limit, spent: b.spent, cats: b.cats, icats: b.icats, accs: b.accs, ts: Date.now() })
      })
      .catch(() => { this.error = 'sin_app' })
      .then(() => { if (!this.dead && this.mode === 'home') this.draw() })
  },

  acc() {
    const accs = (this.st && this.st.accs) || []
    return accs.find((a) => a.id === store.spendAcc()) || accs[0] || null
  },

  send(cat) {
    const acc = this.acc()
    if (!acc) { toast('Sin cuentas en Al Día'); return }
    const amount = cents(this.expr)
    this.mode = 'home'; this.draw(); toast('Anotando…')
    const id = Date.now().toString(36) + Math.floor(Math.random() * 1e6).toString(36)
    phoneRequest(this, { method: 'post', url: URL, timeout: 8000, headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ id, type: this.kind, amount, cat: cat ? cat.id : '', acc: acc.id }) })
      .then((r) => {
        const b = body(r)
        if (r.status !== 200 || !b || !b.ok) { toast('No se anotó: abre Al Día en el teléfono'); return }
        buzz(); toast(`${this.kind === 'in' ? 'Ingreso' : 'Gasto'} de ${money(amount)} anotado`)
        this.st = b; this.fresh = true; this.expr = ''
        store.setSpendLast({ limit: b.limit, spent: b.spent, cats: b.cats, accs: b.accs, ts: Date.now() })
      })
      .catch(() => toast('No se anotó: sin teléfono'))
      .then(() => { if (!this.dead && this.mode === 'home') this.draw() })
  },

  clearKeys() { this.keys.splice(0).forEach((w) => { try { ui.deleteWidget(w) } catch (e) { /* ya */ } }) },

  draw() {
    this.clearKeys()
    const s = this.s
    s.clear()
    if (this.mode === 'amount') return this.drawKeypad()
    if (this.mode === 'cat') {
      s.title((this.kind === 'in' ? 'Ingreso ' : 'Gasto ') + money(cents(this.expr)))
      s.note(this.kind === 'in' ? '¿De qué?' : '¿En qué?')
      const cats = (this.st && (this.kind === 'in' ? this.st.icats : this.st.cats)) || []
      cats.forEach((c) => s.card(c.n, null, { onClick: () => this.send(c) }))
      s.card('Sin categoría', 'No cuenta en las gráficas', { bg: C.variant, onClick: () => this.send(null) })
      s.card('Cambiar monto', null, { bg: C.variant, onClick: () => { this.mode = 'amount'; this.draw() } })
      s.end()
      return
    }
    if (this.mode === 'acc') {
      s.title('¿De qué cuenta?')
      ;((this.st && this.st.accs) || []).forEach((a) => s.card(a.n, a.id === (this.acc() || {}).id ? 'La de siempre' : null,
        { bg: a.id === (this.acc() || {}).id ? C.primary : C.tonal, fg: a.id === (this.acc() || {}).id ? C.onPrimary : C.text,
          subFg: a.id === (this.acc() || {}).id ? C.onPrimary : C.dim,
          onClick: () => { store.setSpendAcc(a.id); this.mode = 'home'; this.draw() } }))
      s.end()
      return
    }
    s.title('Gastos hoy')
    const sum = summary(this.st)
    if (sum) {
      s.info(sum.big, sum.small, TONE[sum.color])
      if (!this.fresh && this.st.ts) s.note(this.error ? 'Sin teléfono: es lo último que supe' : 'Actualizando…')
    } else s.info(this.error ? 'Sin teléfono' : 'Buscando…', this.error ? 'Abre Al Día en el teléfono' : '')
    const acc = this.acc()
    if (this.st && this.st.accs) {
      const start = (kind) => { if (!acc) { toast('Agrega una cuenta en Al Día'); return } this.kind = kind; this.expr = ''; this.mode = 'amount'; this.draw() }
      s.card('+ Anotar gasto', acc ? `de ${acc.n}` : 'Sin cuentas en Al Día', { bg: C.primary, fg: C.onPrimary, subFg: C.onPrimary, onClick: () => start('out') })
      s.card('+ Anotar ingreso', acc ? `a ${acc.n} (efectivo, etc.)` : null, { onClick: () => start('in') })
      if (this.st.accs.length > 1) s.card('Cambiar cuenta', acc ? acc.n : null, { bg: C.variant, onClick: () => { this.mode = 'acc'; this.draw() } })
    }
    if (this.error) s.card('Reintentar', null, { bg: C.variant, onClick: () => this.load() })
    s.end()
  },

  /** Teclado fijo, lejos de las esquinas redondas: monto arriba, 1-9, punto, 0, borrar; abajo Salir y Siguiente. */
  drawKeypad() {
    const add = (w) => { this.keys.push(w); return w }
    const PAD = 26; const GAP = 8
    const inc = this.kind === 'in'
    add(ui.createWidget(ui.widget.TEXT, { x: PAD, y: 44, w: W - 2 * PAD, h: 30, text: inc ? 'Ingreso' : 'Gasto', text_size: 24,
      color: inc ? 0x6dd58c : C.error, align_h: ui.align.CENTER_H, align_v: ui.align.CENTER_V }))
    const shown = add(ui.createWidget(ui.widget.TEXT, { x: PAD, y: 74, w: W - 2 * PAD, h: 58, text: this.expr ? '$' + this.expr : '$0',
      text_size: 48, color: this.expr ? C.text : C.dim, align_h: ui.align.CENTER_H, align_v: ui.align.CENTER_V }))
    const rows = [['1', '2', '3', '<'], ['4', '5', '6', '.'], ['7', '8', '9', '0']]
    const gy = 140
    const kh = Math.floor((H - gy - 40 - 3 * GAP) / 4)
    const kw = Math.floor((W - 2 * PAD - 3 * GAP) / 4)
    const key = (x, y, w, label, bg, fg, onTap, size = 34) => {
      const r = add(ui.createWidget(ui.widget.FILL_RECT, { x, y, w, h: kh, radius: 20, color: bg }))
      const t = add(ui.createWidget(ui.widget.TEXT, { x, y, w, h: kh, text: label, text_size: size, color: fg, align_h: ui.align.CENTER_H, align_v: ui.align.CENTER_V }))
      let down = false
      const on = () => { down = true; r.setProperty(ui.prop.MORE, { color: 0x4a5260 }) }
      const off = () => { if (!down) return; down = false; r.setProperty(ui.prop.MORE, { color: bg }); onTap() }
      ;[r, t].forEach((w) => { w.addEventListener(ui.event.CLICK_DOWN, on); w.addEventListener(ui.event.CLICK_UP, off) })
    }
    const type = (k) => {
      this.expr = press(this.expr, k)
      shown.setProperty(ui.prop.MORE, { text: this.expr ? '$' + this.expr : '$0', color: this.expr ? C.text : C.dim })
    }
    rows.forEach((row, i) => row.forEach((k, j) => key(PAD + j * (kw + GAP), gy + i * (kh + GAP), kw, k === '<' ? 'Borra' : k,
      k === '<' || k === '.' ? 0x3a404a : C.tonal, C.text, () => type(k), k === '<' ? 22 : 34)))
    const y4 = gy + 3 * (kh + GAP)
    key(PAD, y4, kw, 'Salir', C.variant, C.dim, () => { this.mode = 'home'; this.expr = ''; this.draw() }, 22)
    key(PAD + kw + GAP, y4, W - 2 * PAD - kw - GAP, 'Siguiente', C.primary, C.onPrimary, () => {
      if (cents(this.expr) <= 0) { toast('Escribe el monto'); return }
      this.mode = 'cat'; this.draw()
    }, 30)
  },
}))
