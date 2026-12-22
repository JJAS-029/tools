// Screen builder for the Bip Max (432×514, AMOLED): a vertical list of titles, values and
// tappable cards that the page can clear and redraw. Black background; one look for all tools.
import ui from '@zos/ui'
import { getDeviceInfo } from '@zos/device'
import { scrollTo } from '@zos/page'
import { showToast } from '@zos/interaction'
import { Vibrator, VIBRATOR_SCENE_SHORT_MIDDLE, VIBRATOR_SCENE_STRONG_REMINDER } from '@zos/sensor'

const { width: W } = getDeviceInfo()
// Thin margins: the Bip Max screen is almost square, the corners barely round (user, 2026-12-21: use more screen).
const PAD = 8
const GAP = 8

/** Colors: the same roles everywhere (primary = the main action, tonal = normal, dim = secondary). */
export const C = {
  text: 0xffffff,
  dim: 0xa9b0bd,
  primary: 0xa8c7fa,
  onPrimary: 0x062e6f,
  tonal: 0x2b3038,
  variant: 0x1b1e24,
  warn: 0xf5cc53,
  error: 0xf26868,
}

/** Rough text height for wrapping (the font is ~0.55 em wide per char). */
function textHeight(text, size, w) {
  const perLine = Math.max(1, Math.floor(w / (size * 0.55)))
  const lines = String(text).split('\n').reduce((a, l) => a + Math.max(1, Math.ceil(l.length / perLine)), 0)
  return Math.ceil(lines * size * 1.3)
}

export function makeScreen() {
  const widgets = []
  let y = 0
  const add = (w) => { widgets.push(w); return w }
  const text = (t, size, color, x = PAD, w = W - 2 * PAD, align = ui.align.CENTER_H) => {
    const h = textHeight(t, size, w)
    add(ui.createWidget(ui.widget.TEXT, {
      x, y, w, h, text: String(t), text_size: size, color,
      align_h: align, align_v: ui.align.CENTER_V, text_style: ui.text_style.WRAP,
    }))
    y += h
  }
  return {
    clear() {
      widgets.splice(0).forEach((w) => ui.deleteWidget(w))
      y = 0
      scrollTo({ y: 0 })
    },
    space(n = GAP) { y += n },
    /** The tool's name at the top (under the system time). */
    title(t) { y += 28; text(t, 32, C.text); y += GAP },
    /** A key value: big line + small line. */
    info(big, small, color = C.text) {
      text(big, 38, color)
      if (small) text(small, 24, C.dim)
      y += GAP
    },
    /** A quiet tip or explanation. */
    note(t) { text(t, 22, C.dim); y += GAP },
    /** A colored stripe + text (route legs: information, not a button). */
    stripe(color, big, small) {
      const top = y
      const w = W - 2 * PAD - 22
      text(big, 29, color, PAD + 22, w, ui.align.LEFT)
      if (small) text(small, 23, C.dim, PAD + 22, w, ui.align.LEFT)
      add(ui.createWidget(ui.widget.FILL_RECT, { x: PAD, y: top + 4, w: 8, h: y - top - 8, radius: 4, color }))
      y += GAP
    },
    /**
     * A tappable card. onLong (hold ≥ 0.6 s) is for what deletes or ends something; a plain tap
     * on such a card only says «Mantén presionado».
     */
    card(label, sub, { bg = C.tonal, fg = C.text, subFg = C.dim, onClick, onLong } = {}) {
      const top = y
      const w = W - 2 * PAD
      const inner = w - 32
      const lh = textHeight(label, 31, inner)
      const sh = sub ? textHeight(sub, 23, inner) : 0
      const h = Math.max(88, lh + sh + 24)
      const rect = add(ui.createWidget(ui.widget.FILL_RECT, { x: PAD, y: top, w, h, radius: 28, color: bg }))
      const t1 = add(ui.createWidget(ui.widget.TEXT, {
        x: PAD + 16, y: top + (h - lh - sh) / 2, w: inner, h: lh, text: label, text_size: 31, color: fg,
        align_h: ui.align.LEFT, align_v: ui.align.CENTER_V, text_style: ui.text_style.WRAP,
      }))
      const parts = [rect, t1]
      if (sub) parts.push(add(ui.createWidget(ui.widget.TEXT, {
        x: PAD + 16, y: top + (h - lh - sh) / 2 + lh, w: inner, h: sh, text: sub, text_size: 23, color: subFg,
        align_h: ui.align.LEFT, align_v: ui.align.CENTER_V, text_style: ui.text_style.WRAP,
      })))
      let down = 0
      const press = () => { down = Date.now(); rect.setProperty(ui.prop.MORE, { color: lighten(bg) }) }
      const release = () => {
        rect.setProperty(ui.prop.MORE, { color: bg })
        const held = Date.now() - down >= 600
        if (onLong && held) { buzz(); onLong() }
        else if (onLong && !onClick) toast('Mantén presionado')
        else if (onClick) onClick()
      }
      parts.forEach((p) => {
        p.addEventListener(ui.event.CLICK_DOWN, press)
        p.addEventListener(ui.event.CLICK_UP, release)
      })
      y = top + h + GAP
    },
    /** A line whose text/color the page changes later (rest countdown): returns set(text, color). */
    live(t, size = 38, color = C.text) {
      const h = Math.ceil(size * 1.4)
      const w = add(ui.createWidget(ui.widget.TEXT, {
        x: PAD, y, w: W - 2 * PAD, h, text: String(t), text_size: size, color,
        align_h: ui.align.CENTER_H, align_v: ui.align.CENTER_V,
      }))
      y += h + GAP
      return (text, c) => w.setProperty(ui.prop.MORE, c === undefined ? { text: String(text) } : { text: String(text), color: c })
    },
    /** [ − ]  value  [ + ]: returns set(text) to update the value without redrawing the screen. */
    stepper(value, onMinus, onPlus) {
      const top = y
      const h = 96
      const bw = 112
      const btn = (x, label, fn) => {
        const r = add(ui.createWidget(ui.widget.FILL_RECT, { x, y: top, w: bw, h, radius: 28, color: C.tonal }))
        const t = add(ui.createWidget(ui.widget.TEXT, {
          x, y: top, w: bw, h, text: label, text_size: 48, color: C.text,
          align_h: ui.align.CENTER_H, align_v: ui.align.CENTER_V,
        }))
        ;[r, t].forEach((p) => {
          p.addEventListener(ui.event.CLICK_DOWN, () => r.setProperty(ui.prop.MORE, { color: lighten(C.tonal) }))
          p.addEventListener(ui.event.CLICK_UP, () => { r.setProperty(ui.prop.MORE, { color: C.tonal }); fn() })
        })
      }
      btn(PAD, '−', onMinus)
      btn(W - PAD - bw, '+', onPlus)
      const v = add(ui.createWidget(ui.widget.TEXT, {
        x: PAD + bw, y: top, w: W - 2 * PAD - 2 * bw, h, text: String(value), text_size: 36, color: C.text,
        align_h: ui.align.CENTER_H, align_v: ui.align.CENTER_V,
      }))
      y = top + h + GAP
      return (text) => v.setProperty(ui.prop.MORE, { text: String(text) })
    },
    /** Room at the bottom so the last card isn't under the round-ish corner. */
    end() { y += 40; add(ui.createWidget(ui.widget.FILL_RECT, { x: 0, y, w: 1, h: 1, color: 0x000000 })) },
  }
}

function lighten(c) {
  const f = (v) => Math.min(255, v + 40)
  return (f((c >> 16) & 255) << 16) | (f((c >> 8) & 255) << 8) | f(c & 255)
}

export function toast(content) { showToast({ content }) }

const vib = new Vibrator()
/** Short: a tap that did something. */
export function buzz() { vib.stop(); vib.setMode(VIBRATOR_SCENE_SHORT_MIDDLE); vib.start() }
/** Strong: transfers, «bajas en la siguiente», arrival. */
export function bigBuzz() { vib.stop(); vib.setMode(VIBRATOR_SCENE_STRONG_REMINDER); vib.start(); setTimeout(() => vib.stop(), 1500) }
