// Gastos hoy: lo que aún puedes gastar y el teclado del monto. Lógica pura (probada con node).

/** Una tecla: sin segundo punto, máximo 2 decimales, máximo 7 dígitos de pesos. */
export function press(s, k) {
  if (k === '<') return s.slice(0, -1)
  if (k === '.') return s.indexOf('.') >= 0 ? s : (s || '0') + '.'
  const dot = s.indexOf('.')
  if (dot >= 0 && s.length - dot > 2) return s
  if (dot < 0 && s.replace(/^0+/, '').length >= 7) return s
  if (s === '0') return k
  return s + k
}

/** «12.5» → 1250 centavos (0 si no hay monto). */
export function cents(s) {
  if (!s || s === '.') return 0
  const [p, c = ''] = s.split('.')
  return (parseInt(p || '0', 10) || 0) * 100 + (parseInt((c + '00').slice(0, 2), 10) || 0)
}

/** 123456 → «$1,234.56»; sin centavos si son .00 → «$1,234». */
export function money(c) {
  const neg = c < 0
  const a = Math.abs(Math.round(c))
  const p = String(Math.floor(a / 100)).replace(/\B(?=(\d{3})+(?!\d))/g, ',')
  const d = a % 100
  return (neg ? '-' : '') + '$' + p + (d ? '.' + String(d).padStart(2, '0') : '')
}

/** Lo que dice arriba: {big, small, color: 'ok'|'warn'|'over'|'none'}. */
export function summary(st) {
  if (!st) return null
  if (st.limit > 0) {
    const left = st.limit - st.spent
    if (left >= 0) return { big: money(left), small: `puedes gastar hoy · llevas ${money(st.spent)}`, color: left < st.limit * 0.2 ? 'warn' : 'ok' }
    return { big: money(-left), small: `arriba de tu límite de ${money(st.limit)}`, color: 'over' }
  }
  return { big: money(st.spent), small: 'llevas hoy (pon un límite en Al Día → Hoy)', color: 'none' }
}
