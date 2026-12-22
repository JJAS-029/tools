// Carátula M3 Expressive (Bip Max, 432×514). La hora y la fecha a la derecha (con manga o chamarra
// se ve esa mitad); clima, sol y lo demás a la izquierda. Cinco espacios editables y cuatro temas de
// color: mantener presionada la carátula → Editar. Imágenes y posiciones: design/gen.py → layout.js.
import ui from '@zos/ui'
import { L } from './layout'
import { solar } from './sun'

// Los widgets de carátula viven en el hmUI global (la API nueva no los documenta); @zos/ui de respaldo.
const U = typeof hmUI !== 'undefined' ? hmUI : ui
const NORMAL = U.show_level.ONLY_NORMAL
const AOD = U.show_level.ONLY_AOD
const range = (n) => Array.from({ length: n }, (_, i) => i)

/** Datos que se pueden poner en cada espacio. */
const KINDS = {
  step: { edit: 'STEP', data: 'STEP' },
  heart: { edit: 'HEART', data: 'HEART' },
  cal: { edit: 'CAL', data: 'CAL' },
  bat: { edit: 'BATTERY', data: 'BATTERY', unit: 'pct' },
  uv: { edit: 'UVI', data: 'UVI' },
  hum: { edit: 'HUMIDITY', data: 'HUMIDITY', unit: 'pct' },
  dist: { edit: 'DISTANCE', data: 'DISTANCE', unit: 'km' },
  temp: { edit: 'WEATHER', data: 'WEATHER_CURRENT', unit: 'deg' },
}
const SLOTS = [
  { id: 'cookie', edit: 101, def: 'temp' },
  { id: 'wide', edit: 102, def: 'step' },
  { id: 'left', edit: 103, def: 'heart' },
  { id: 'burst', edit: 104, def: 'uv', only: ['uv', 'temp', 'bat', 'hum', 'heart'] }, // cifras cortas: caben en la estrella
  { id: 'right', edit: 105, def: 'bat' },
]

const kindOf = (type) => Object.keys(KINDS).find((k) => U.edit_type[KINDS[k].edit] === type)

function themeIndex() {
  const bg = U.createWidget(U.widget.WATCHFACE_EDIT_BG, {
    edit_id: 1, x: 0, y: 0, w: L.W, h: L.H,
    // Al editar el color se ve la carátula completa con cada tema; fuera de edición la tapa el fondo negro
    bg_config: L.themes.map((name, i) => ({ id: i + 1, preview: `edit/theme${i}.png`, path: `bg/theme${i}.png` })),
    count: L.themes.length, default_id: 1,
    fg: 'edit/fg.png', tips_x: 131, tips_y: 230, tips_bg: 'edit/tips.png',
  })
  const id = Number(bg.getProperty(U.prop.CURRENT_TYPE)) || 1
  return Math.min(L.themes.length, Math.max(1, id)) - 1
}

function slot(t, s) {
  const [x, y, w, h] = L.slots[s.id].box
  const cfg = L.slots[s.id]
  const p = `t${t}/${s.id}`
  const options = (s.only || Object.keys(KINDS)).map((k) => ({
    type: U.edit_type[KINDS[k].edit],
    preview: `${p}/p_${k}.png`,
  }))
  const group = U.createWidget(U.widget.WATCHFACE_EDIT_GROUP, {
    edit_id: s.edit, x: x - 4, y: y - 4, w: w + 8, h: h + 8,
    select_image: `edit/${s.id}_sel.png`, un_select_image: `edit/${s.id}_unsel.png`,
    default_type: U.edit_type[KINDS[s.def].edit], optional_types: options, count: options.length,
    // El letrero del editor siempre dentro de la pantalla
    tips_BG: 'edit/tips.png', tips_x: Math.min(L.W - 4 - (x - 4) - 170, Math.max(8 - x, Math.round((w + 8 - 170) / 2))), tips_y: y > 300 ? -50 : h + 14, tips_width: 170,
  })
  let kind = kindOf(group.getProperty(U.prop.CURRENT_TYPE)) || s.def
  if (s.only && s.only.indexOf(kind) < 0) kind = s.def
  const k = KINDS[kind]

  U.createWidget(U.widget.IMG, { x, y, src: `${p}/bg.png`, show_level: NORMAL })
  const num = (nx, ny, nw) => {
    const opts = {
      x: nx, y: ny, w: nw, h: cfg.num_h,
      type: U.data_type[k.data],
      font_array: range(10).map((i) => `${p}/${i}.png`),
      h_space: 0, align_h: U.align.CENTER_H,
      dot_image: `${p}/dot.png`, negative_image: `${p}/minus.png`, invalid_image: `${p}/none.png`,
      show_level: NORMAL,
    }
    if (k.unit) { opts.unit_en = opts.unit_sc = opts.unit_tc = `${p}/${k.unit}.png` }
    return U.createWidget(U.widget.TEXT_IMG, opts)
  }

  if (s.id === 'cookie' && kind === 'temp') {
    // El clima completo: dibujo, temperatura y cómo está
    const icons = range(29).map((i) => `${p}/w${i}.png`)
    U.createWidget(U.widget.IMG_LEVEL, { x: x + (w - L.weather_icon) / 2, y: y + 30, image_array: icons, image_length: 29, type: U.data_type.WEATHER, show_level: NORMAL })
    num(x, y + 80, w)
    U.createWidget(U.widget.IMG_LEVEL, { x, y: y + 80 + cfg.num_h, image_array: range(29).map((i) => `${p}/wn${i}.png`), image_length: 29, type: U.data_type.WEATHER, show_level: NORMAL })
  } else if (s.id === 'cookie') {
    U.createWidget(U.widget.IMG, { x: x + (w - cfg.icon) / 2, y: y + 34, src: `${p}/i_${kind}.png`, show_level: NORMAL })
    num(x, y + 84, w)
    U.createWidget(U.widget.IMG, { x, y: y + 84 + cfg.num_h, src: `${p}/l_${kind}.png`, show_level: NORMAL })
  } else if (cfg.layout === 'v') {
    const top = y + (h - cfg.icon - cfg.num_h) / 2 + 2
    U.createWidget(U.widget.IMG, { x: x + (w - cfg.icon) / 2, y: top, src: `${p}/i_${kind}.png`, show_level: NORMAL })
    num(x, top + cfg.icon - 2, w)
  } else {
    U.createWidget(U.widget.IMG, { x: x + cfg.pad, y: y + (h - cfg.icon) / 2, src: `${p}/i_${kind}.png`, show_level: NORMAL })
    num(x + cfg.pad + cfg.icon, y + (h - cfg.num_h) / 2, w - cfg.pad - cfg.icon - 12)
  }
  // Un toque abre la app del reloj de ese dato (ritmo, clima, batería…)
  try {
    U.createWidget(U.widget.IMG_CLICK, { x, y, w, h, src: `edit/${s.id}_tap.png`, type: U.data_type[k.data], show_level: NORMAL })
  } catch (e) { /* sin app para ese dato */ }
}

/** Fecha «LUN 21» alineada a la derecha; se acomoda al cambiar el día (cambia el ancho). */
function makeDate(dir, level) {
  const week = U.createWidget(U.widget.IMG, { x: L.date.x, y: L.date.y, src: `${dir}/w1.png`, show_level: level })
  const d1 = U.createWidget(U.widget.IMG, { x: L.date.x, y: L.date.y, src: `${dir}/0.png`, show_level: level })
  const d2 = U.createWidget(U.widget.IMG, { x: L.date.x, y: L.date.y, src: `${dir}/0.png`, show_level: level })
  return (now) => {
    const day = now.getDate()
    const digits = String(day).split('').map(Number)
    const dw = digits.reduce((a, n) => a + L.date_digit_w[n], 0)
    let x = L.date.x + L.date.w - dw
    const wk = (now.getDay() + 6) % 7 + 1 // lunes = 1
    week.setProperty(U.prop.MORE, { x: x - L.week_w, y: L.date.y, src: `${dir}/w${wk}.png` })
    const parts = [d1, d2]
    parts.forEach((img, i) => {
      if (i < digits.length) {
        img.setProperty(U.prop.MORE, { x, y: L.date.y, src: `${dir}/${digits[i]}.png` })
        img.setProperty(U.prop.VISIBLE, true)
        x += L.date_digit_w[digits[i]]
      } else img.setProperty(U.prop.VISIBLE, false)
    })
  }
}

/** Salida y puesta del sol (del clima del teléfono); el punto recorre el arco durante el día. */
function sunTimes(now) {
  try {
    const w = hmSensor.createSensor(hmSensor.id.WEATHER).getForecastWeather()
    const d = w && w.tideData && w.tideData.data && w.tideData.data[0]
    if (d && d.sunrise && d.sunset && (d.sunrise.hour || d.sunset.hour)) {
      return { rise: d.sunrise.hour * 60 + d.sunrise.minute, set: d.sunset.hour * 60 + d.sunset.minute }
    }
  } catch (e) { /* sin clima: se calcula */ }
  return solar(now, -now.getTimezoneOffset()) // CDMX
}

const two = (n) => String(n).padStart(2, '0')

WatchFace({
  build() {
    const t = themeIndex()
    U.createWidget(U.widget.FILL_RECT, { x: 0, y: 0, w: L.W, h: L.H, color: 0x000000, show_level: NORMAL | AOD })

    // Hora en dos renglones (normal y siempre encendida)
    const time = (dir, level) => U.createWidget(U.widget.IMG_TIME, {
      hour_zero: 1, hour_startX: L.hour.x, hour_startY: L.hour.y, hour_array: range(10).map((i) => `${dir}/${i}.png`),
      hour_space: 0, hour_align: U.align.LEFT,
      minute_zero: 1, minute_startX: L.minute.x, minute_startY: L.minute.y, minute_array: range(10).map((i) => `${dir}/${i}.png`),
      minute_space: 0, minute_follow: 0, minute_align: U.align.LEFT,
      show_level: level,
    })
    time(`t${t}/time`, NORMAL)
    time('aod', AOD)
    const dates = [makeDate(`t${t}/date`, NORMAL), makeDate('aod/date', AOD)]

    // Adornos
    U.createWidget(U.widget.IMG, { x: L.wave.x, y: L.wave.y, src: `t${t}/wave.png`, show_level: NORMAL })
    U.createWidget(U.widget.IMG, { x: L.spark_big.x, y: L.spark_big.y, src: `t${t}/spark_big.png`, show_level: NORMAL })
    U.createWidget(U.widget.IMG, { x: L.spark_small.x, y: L.spark_small.y, src: `t${t}/spark_small.png`, show_level: NORMAL })

    // Arco del sol
    const a = L.arc
    U.createWidget(U.widget.IMG, { x: a.x, y: a.y, src: 'deco/arc.png', show_level: NORMAL })
    const dot = U.createWidget(U.widget.IMG, { x: a.x, y: a.y, src: 'deco/sun.png', show_level: NORMAL })
    const sunText = (box) => U.createWidget(U.widget.TEXT_IMG, {
      x: box.x, y: box.y, w: box.w, h: L.sun_h, font_array: range(10).map((i) => `sun/${i}.png`),
      dot_image: 'sun/colon.png', h_space: 0, align_h: box === L.sunrise ? U.align.LEFT : U.align.RIGHT,
      text: '00.00', show_level: NORMAL,
    })
    const rise = sunText(L.sunrise)
    const set = sunText(L.sunset)

    SLOTS.forEach((s) => slot(t, s))

    // Sin temporizador: la fecha al cambiar de día (también en siempre encendida); el sol cada minuto
    // solo con la pantalla prendida, y solo mueve el punto si de verdad cambió de lugar.
    let day = -1
    let sun = null
    let shown = ''
    const updateDay = (now) => {
      if (now.getDate() === day) return
      day = now.getDate()
      dates.forEach((f) => f(now))
      sun = sunTimes(now) // el clima del teléfono se lee una vez al día
      rise.setProperty(U.prop.TEXT, `${two(Math.floor(sun.rise / 60))}.${two(sun.rise % 60)}`)
      set.setProperty(U.prop.TEXT, `${two(Math.floor(sun.set / 60))}.${two(sun.set % 60)}`)
    }
    const updateSun = (now) => {
      const m = now.getHours() * 60 + now.getMinutes()
      let x, y, src
      if (m >= sun.rise && m <= sun.set) {
        // De día: el sol sube y baja por la campana
        const u = (m - sun.rise) / (sun.set - sun.rise)
        x = a.x + a.w * u
        y = a.y + a.h - (a.h - 4) * Math.exp(-((u - 0.5) ** 2) / 0.045)
        src = 'deco/sun.png'
      } else {
        // De noche: la luna regresa por el horizonte, de la puesta al amanecer
        const night = 1440 - sun.set + sun.rise
        const u = ((m - sun.set + 1440) % 1440) / night
        x = a.x + a.w * (1 - u)
        y = a.y + a.h - 6
        src = 'deco/moon.png'
      }
      const more = { x: Math.round(x - 12), y: Math.round(y - 12), w: 24, h: 24, src }
      const key = `${more.x},${more.y},${src}`
      if (key !== shown) { shown = key; dot.setProperty(U.prop.MORE, more) }
    }
    const update = () => { const now = new Date(); updateDay(now); updateSun(now) }
    this.awake = true
    update()
    this.onMinute = () => { if (this.awake) update(); else updateDay(new Date()) } // apagada: solo revisa el día
    this.onDay = () => updateDay(new Date())
    try {
      this.T = hmSensor.createSensor(hmSensor.id.TIME)
      this.T.addEventListener(this.T.event.MINUTEEND, this.onMinute)
      if (this.T.event.DAYCHANGE != null) this.T.addEventListener(this.T.event.DAYCHANGE, this.onDay)
    } catch (e) { this.T = null }
    U.createWidget(U.widget.WIDGET_DELEGATE, {
      resume_call: () => { this.awake = true; update() },
      pause_call: () => { this.awake = false },
    })
  },
  onDestroy() {
    if (!this.T) return
    try {
      this.T.removeEventListener(this.T.event.MINUTEEND, this.onMinute)
      if (this.T.event.DAYCHANGE != null) this.T.removeEventListener(this.T.event.DAYCHANGE, this.onDay)
    } catch (e) { /* nada */ }
  },
})
