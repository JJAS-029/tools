// Gym actions on the watch: the rest timer (one alarm that opens the set screen and vibrates even
// with the screen off), finishing a session and sending finished sessions to the PC.
import { set as alarmSet, cancel as alarmCancel } from '@zos/alarm'
import { store } from './store'
import { payload, summary } from './gym'

/** Starts the rest after a set: [sec] seconds; replaces any rest already running. */
export function startRest(sec) {
  stopRest()
  let alarm = 0
  try { alarm = alarmSet({ url: 'page/gymset', delay: sec, param: 'descanso', store: true }) || 0 } catch (e) { alarm = 0 }
  store.setGymRest({ until: Date.now() + sec * 1000, alarm })
}

/** Ends the rest early (or when the screen is showing it): no alarm later. */
export function stopRest() {
  const r = store.gymRest()
  if (r && r.alarm) { try { alarmCancel(r.alarm) } catch (e) {} }
  store.setGymRest(null)
}

/** Keeps the countdown but cancels the alarm (the screen is showing it). */
export function dropRestAlarm() {
  const r = store.gymRest()
  if (r && r.alarm) { try { alarmCancel(r.alarm) } catch (e) {} r.alarm = 0; store.setGymRest(r) }
}

/** Seconds of rest left (0 = not resting). */
export function restLeft() {
  const r = store.gymRest()
  return r ? Math.max(0, Math.ceil((r.until - Date.now()) / 1000)) : 0
}

/** Finishes the session: it moves to «Por copiar» (the summary screen sends it to the PC). Returns its id. */
export function finishSession() {
  stopRest()
  const ses = store.gymSes()
  if (!ses) return 0
  ses.e = Date.now()
  const list = store.gymCopy()
  list.push({ id: ses.s, dia: ses.r.dia, nombre: ses.r.nombre, s: ses.s, e: ses.e, lines: summary(ses), p: payload(ses), sent: false })
  store.setGymCopy(list)
  store.setGymSes(null)
  return ses.s
}

/** Sends the finished sessions the PC doesn't have yet (quietly; retried when Gym opens). */
const sending = {}
export function sendPending(page) {
  store.gymCopy().filter((x) => !x.sent && x.p && !sending[x.id]).forEach((x) => {
    sending[x.id] = true
    page.request({ method: 'gym_sesion', params: x.p }, { timeout: 15000 })
      .then((r) => {
        if (!r || !r.ok) return
        const list = store.gymCopy()
        const it = list.find((y) => y.id === x.id)
        if (it) { it.sent = true; delete it.p; store.setGymCopy(tidy(list)) }
      })
      .catch(() => {})
      .then(() => { delete sending[x.id] })
  })
}

/** «Copiado ✓»: it leaves «Por copiar» (kept until the PC has it, so nothing is lost). */
export function markCopied(id) {
  const list = store.gymCopy()
  const it = list.find((y) => y.id === id)
  if (it) it.copied = true
  store.setGymCopy(tidy(list))
}

/** Finished sessions the PC doesn't have yet. */
export const unsent = () => store.gymCopy().filter((y) => !y.sent).length

const tidy = (list) => list.filter((y) => !(y.copied && y.sent))

/** Sessions still to copy into KeepStrong. */
export const toCopy = () => store.gymCopy().filter((y) => !y.copied)
