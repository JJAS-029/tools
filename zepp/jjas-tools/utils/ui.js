// Screen builder for the Bip Max (432×514, AMOLED): a vertical list of titles, values and
// tappable cards that the page can clear and redraw. Black background; one look for all tools.
import ui from '@zos/ui'
import { getDeviceInfo } from '@zos/device'
import { scrollTo } from '@zos/page'
import { showToast } from '@zos/interaction'
import { Vibrator, VIBRATOR_SCENE_SHORT_MIDDLE, VIBRATOR_SCENE_SHORT_LIGHT, VIBRATOR_SCENE_STRONG_REMINDER } from '@zos/sensor'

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

/** Rough text height: wraps word by word like the watch does (the font is ~0.55 em wide per char). */
function textHeight(text, size, w) {
  const perLine = Math.max(1, Math.floor(w / (size * 0.55)))
  let lines = 0
  String(text).split('\n').forEach((para) => {
    lines++
    let len = 0
    para.split(' ').forEach((word) => {
      if (len && len + 1 + word.length > perLine) { lines++; len = 0 }
      while (!len && word.length > perLine) { lines++; word = word.slice(perLine) } // a word longer than a line
      len += (len ? 1 : 0) + word.length
    })
  })
  return Math.ceil(lines * size * 1.3)
}

export function makeScreen() {
  const widgets = []
  const cleanups = [] // timers of the cards and − / + on screen: stopped when it's cleared (no ghost holds)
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
      cleanups.splice(0).forEach((f) => { try { f() } catch (e) { /* ya borrado */ } })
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
     * A tappable card. onLong (hold ≥ 0.6 s) is for what deletes or ends something: it fires (and
     * vibrates) when the 0.6 s are up, not on release; a plain tap on such a card only says
     * «Mantén presionado». Moving the finger (scrolling) or a release without a press does nothing.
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
      let down = false
      let sx = 0
      let sy = 0
      let timer = null
      const cancel = () => {
        down = false
        if (timer) { clearTimeout(timer); timer = null }
        rect.setProperty(ui.prop.MORE, { color: bg })
      }
      const press = (info) => {
        down = true
        sx = (info && info.x) || 0
        sy = (info && info.y) || 0
        rect.setProperty(ui.prop.MORE, { color: lighten(bg) })
        if (timer) clearTimeout(timer)
        if (onLong) timer = setTimeout(() => { timer = null; if (!down) return; cancel(); buzz(); onLong() }, 600)
      }
      const move = (info) => {
        if (down && info && (Math.abs((info.x || 0) - sx) > 16 || Math.abs((info.y || 0) - sy) > 16)) cancel()
      }
      const release = () => {
        if (!down) return // no press here, the hold already fired, or it was a scroll
        cancel()
        if (onClick) onClick()
        else if (onLong) toast('Mantén presionado')
      }
      cleanups.push(() => { down = false; if (timer) { clearTimeout(timer); timer = null } })
      parts.forEach((p) => {
        p.addEventListener(ui.event.CLICK_DOWN, press)
        p.addEventListener(ui.event.CLICK_UP, release)
        if (ui.event.MOVE !== undefined) p.addEventListener(ui.event.MOVE, move)
        if (ui.event.MOVE_OUT !== undefined) p.addEventListener(ui.event.MOVE_OUT, cancel)
      })
      y = top + h + GAP
    },
    /**
     * A centered image that turns (the Lugares arrow): returns { turn(deg), src(name) }.
     * It only touches the widget when the angle moved 4° or more (the compass reports many times a second).
     */
    dial(src, size) {
      const x = Math.round((W - size) / 2)
      const img = add(ui.createWidget(ui.widget.IMG, {
        x, y, w: size, h: size, src, pos_x: 0, pos_y: 0, center_x: size / 2, center_y: size / 2, angle: 0,
      }))
      y += size + GAP
      let last = 0
      let cur = src
      return {
        turn(deg) {
          const a = ((Math.round(deg) % 360) + 360) % 360
          if (Math.abs(((a - last + 540) % 360) - 180) < 4) return
          last = a
          img.setProperty(ui.prop.MORE, { x, y: img.getProperty(ui.prop.Y), w: size, h: size, src: cur, pos_x: 0, pos_y: 0, center_x: size / 2, center_y: size / 2, angle: a })
        },
        src(name) {
          if (name === cur) return
          cur = name
          if (name !== src) last = 0 // the «here» dot is never turned
          img.setProperty(ui.prop.MORE, { x, y: img.getProperty(ui.prop.Y), w: size, h: size, src: cur, pos_x: 0, pos_y: 0, center_x: size / 2, center_y: size / 2, angle: last })
        },
      }
    },
    /** A line whose text/color the page changes later (rest countdown): returns set(text, color). */
    live(t, size = 38, color = C.text) {
      const h = Math.ceil(size * 1.4)
      const w = add(ui.createWidget(ui.widget.TEXT, {
        x: PAD, y, w: W - 2 * PAD, h, text: String(t), text_size: size, color,
        align_h: ui.align.CENTER_H, align_v: ui.align.CENTER_V,
      }))
      y += h + GAP
      let shown = `${t}|${color}`
      return (text, c) => {
        const key = `${text}|${c === undefined ? color : c}`
        if (key === shown) return // the same thing: don't touch the screen
        shown = key
        if (c !== undefined) color = c
        w.setProperty(ui.prop.MORE, { text: String(text), color })
      }
    },
    /**
     * [ − ]  value  [ + ]: returns set(text) to update the value without redrawing the screen.
     * Each step vibrates softly; holding a button repeats it (the Bip Max has no crown).
     */
    stepper(value, onMinus, onPlus) {
      const top = y
      const h = 84
      const bw = 112
      const btn = (x, label, fn) => {
        const r = add(ui.createWidget(ui.widget.FILL_RECT, { x, y: top, w: bw, h, radius: 28, color: C.tonal }))
        const t = add(ui.createWidget(ui.widget.TEXT, {
          x, y: top, w: bw, h, text: label, text_size: 48, color: C.text,
          align_h: ui.align.CENTER_H, align_v: ui.align.CENTER_V,
        }))
        let wait = null
        let rep = null
        let pressed = false
        let repeated = false
        const stop = () => {
          if (wait) { clearTimeout(wait); wait = null }
          if (rep) { clearInterval(rep); rep = null }
          r.setProperty(ui.prop.MORE, { color: C.tonal })
        }
        const step = () => { tick(); fn() }
        cleanups.push(() => { pressed = false; if (wait) clearTimeout(wait); if (rep) clearInterval(rep); wait = rep = null })
        ;[r, t].forEach((p) => {
          p.addEventListener(ui.event.CLICK_DOWN, () => {
            pressed = true
            repeated = false
            r.setProperty(ui.prop.MORE, { color: lighten(C.tonal) })
            if (wait || rep) return
            wait = setTimeout(() => { wait = null; repeated = true; step(); rep = setInterval(step, 180) }, 400)
          })
          p.addEventListener(ui.event.CLICK_UP, () => {
            const once = pressed && !repeated
            pressed = false
            stop()
            if (once) step()
          })
          if (ui.event.MOVE_OUT !== undefined) p.addEventListener(ui.event.MOVE_OUT, () => { pressed = false; stop() })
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
let bigTimer = null
const stopBig = () => { if (bigTimer) { clearTimeout(bigTimer); bigTimer = null } }
/** Short: a tap that did something. */
export function buzz() { stopBig(); vib.stop(); vib.setMode(VIBRATOR_SCENE_SHORT_MIDDLE); vib.start() }
/** Softest: each − / + step. */
export function tick() {
  stopBig(); vib.stop()
  vib.setMode(VIBRATOR_SCENE_SHORT_LIGHT !== undefined ? VIBRATOR_SCENE_SHORT_LIGHT : VIBRATOR_SCENE_SHORT_MIDDLE)
  vib.start()
}
/** Strong: transfers, «bajas en la siguiente», arrival. */
export function bigBuzz() {
  stopBig(); vib.stop(); vib.setMode(VIBRATOR_SCENE_STRONG_REMINDER); vib.start()
  bigTimer = setTimeout(() => { bigTimer = null; vib.stop() }, 1500)
}
