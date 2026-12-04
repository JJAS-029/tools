package com.jjas.tools.wear.gym

import org.json.JSONArray
import org.json.JSONObject

/**
 * Gym: today's KeepStrong routine (via the PC) and the session done on the watch.
 * KeepStrong's API can't save a finished workout, so the session ends in a summary
 * to copy by hand into the phone app. Pure logic (org.json only) for JUnit.
 */
/** A set: [kg] always (KeepStrong works in kg); [lb] = what you typed if the machine is in pounds. */
data class GSet(val kg: Double, val reps: Int, val lb: Double? = null)

const val KG_PER_LB = 0.45359237

/** Pounds → kg, 2 decimals like KeepStrong (70 lb → 31.75). */
fun lbToKg(lb: Double): Double = Math.round(lb * KG_PER_LB * 100) / 100.0

/** Kg → pounds, to the nearest half pound (31.8 kg → 70). */
fun kgToLb(kg: Double): Double = Math.round(kg / KG_PER_LB * 2) / 2.0

/** A set as you did it: "31.75×10 (70 lb)" or "18×13". */
fun setText(g: GSet): String =
    if (g.kg == 0.0 && g.lb == null) "${g.reps} reps" // body weight (dominadas): "0×10" read oddly
    else "${fmtKg(g.kg)}×${g.reps}" + (g.lb?.let { " (${fmtKg(it)} lb)" } ?: "")

/** Equal sets in a row grouped (usability audit #8): "2 series de 31.8×10 · 31.8×8". */
fun grouped(sets: List<GSet>): String {
    val out = mutableListOf<Pair<GSet, Int>>()
    sets.forEach { g -> if (out.isNotEmpty() && out.last().first == g) out[out.size - 1] = g to out.last().second + 1 else out += g to 1 }
    return out.joinToString(" · ") { (g, n) -> if (n > 1) "$n series de ${setText(g)}" else setText(g) }
}

/** Same as the plan, allowing for the kg↔lb rounding (70 lb = 31.75 vs the plan's 31.8). */
fun samePlan(did: List<GSet>, plan: List<GSet>): Boolean =
    did.size == plan.size && did.zip(plan).all { (a, b) -> a.reps == b.reps && Math.abs(a.kg - b.kg) < 0.15 }

private fun setJson(g: GSet): JSONObject = JSONObject().put("kg", g.kg).put("reps", g.reps).apply { g.lb?.let { put("lb", it) } }

private fun setFrom(o: JSONObject): GSet =
    GSet(o.optDouble("kg"), o.optInt("reps"), if (o.has("lb")) o.optDouble("lb") else null)

data class Ex(
    val id: String,
    val name: String, // Spanish (from gym/entrena.py) or KeepStrong's
    val original: String, // as KeepStrong shows it
    val rest: Int, // seconds
    val unit: String,
    val sets: List<GSet>,
)

data class Routine(val day: String, val plan: String, val name: String, val exercises: List<Ex>)

fun parseRoutine(json: String): Routine? {
    val j = JSONObject(json)
    if (!j.optBoolean("ok") || !j.optBoolean("hay")) return null
    val arr = j.optJSONArray("ejercicios") ?: JSONArray()
    val ex = (0 until arr.length()).map { i ->
        val e = arr.getJSONObject(i)
        val s = e.optJSONArray("series") ?: JSONArray()
        Ex(
            e.optString("id"), e.optString("nombre"), e.optString("original"),
            e.optInt("descanso", 90), e.optString("unidad", "kg"),
            (0 until s.length()).map { k -> s.getJSONObject(k).let { GSet(it.optDouble("kg"), it.optInt("reps")) } },
        )
    }
    return Routine(j.optString("dia"), j.optString("plan"), j.optString("nombre"), ex)
}

/** The session: what you actually did, exercise by exercise. */
data class Session(
    val routine: Routine,
    val start: Long,
    val end: Long = 0,
    val done: List<List<GSet>> = routine.exercises.map { emptyList() },
    val exIdx: Int = 0, // current exercise
    val lastEx: Int = -1, // exercise of the last logged set (undo works after moving on)
) {
    val finished: Boolean get() = end > 0
    val current: Ex? get() = routine.exercises.getOrNull(exIdx)

    /** Next set: the plan's reps with the weight you're actually using (your last set), or a repeat beyond the plan. */
    fun nextSet(): GSet? {
        val ex = current ?: return null
        val last = done[exIdx].lastOrNull()
        val plan = ex.sets.getOrNull(done[exIdx].size) ?: return last ?: ex.sets.lastOrNull()
        return if (last != null) plan.copy(kg = last.kg, lb = last.lb) else plan
    }

    fun setNumber(): Int = done.getOrNull(exIdx)?.size?.plus(1) ?: 1
}

fun logSet(s: Session, set: GSet): Session =
    s.copy(done = s.done.mapIndexed { i, l -> if (i == s.exIdx) l + set else l }, lastEx = s.exIdx)

/** The exercise whose last set «Deshacer» would remove (the last one logged), or null. */
fun undoTarget(s: Session): Int? =
    (if (s.lastEx >= 0) s.lastEx else s.exIdx).takeIf { s.done.getOrNull(it)?.isNotEmpty() == true }

/** Removes the last logged set and goes back to its exercise (even after it moved on). */
fun undoLast(s: Session): Session {
    val i = undoTarget(s) ?: return s
    return s.copy(done = s.done.mapIndexed { j, l -> if (j == i) l.dropLast(1) else l }, exIdx = i, lastEx = i)
}

fun undoSet(s: Session): Session =
    s.copy(done = s.done.mapIndexed { i, l -> if (i == s.exIdx) l.dropLast(1) else l })

fun nextExercise(s: Session): Session = s.copy(exIdx = (s.exIdx + 1).coerceAtMost(s.routine.exercises.size))

fun prevExercise(s: Session): Session = s.copy(exIdx = (s.exIdx - 1).coerceAtLeast(0))

fun finish(s: Session, now: Long): Session = s.copy(end = now)

/** "31.8", "18", "52.25". */
fun fmtKg(kg: Double): String =
    if (kg == Math.floor(kg)) kg.toLong().toString() else "%.2f".format(java.util.Locale.US, kg).trimEnd('0').trimEnd('.')

/** "15:04 → 15:52 (48 min)". */
fun fmtSpan(start: Long, end: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
    fun hm(t: Long) = java.time.Instant.ofEpochMilli(t).atZone(zone).let { "%02d:%02d".format(it.hour, it.minute) }
    return "${hm(start)} → ${hm(end)} (${(end - start) / 60_000} min)"
}

/** One line per exercise for copying: "80×8 · 80×8 · 82.5×7", plus whether it differs from the plan. */
data class SummaryLine(val name: String, val original: String, val sets: String, val changed: Boolean, val plan: String = "")

fun summary(s: Session): List<SummaryLine> = s.routine.exercises.mapIndexed { i, ex ->
    val did = s.done.getOrElse(i) { emptyList() }
    SummaryLine(
        ex.name, ex.original,
        if (did.isEmpty()) "no hecho" else grouped(did),
        !samePlan(did, ex.sets),
        grouped(ex.sets),
    )
}

/** The session as JSON for the PC (gym/stats/reloj_sesiones.json). */
fun sessionJson(s: Session): String = JSONObject()
    .put("dia", s.routine.day).put("nombre", s.routine.name).put("inicio", s.start).put("fin", s.end)
    .put("ejercicios", JSONArray().apply {
        s.routine.exercises.forEachIndexed { i, ex ->
            put(JSONObject().put("id", ex.id).put("nombre", ex.name).put("series", JSONArray().apply {
                s.done.getOrElse(i) { emptyList() }.forEach { put(setJson(it)) }
            }))
        }
    }).toString()

// ---------- Saved state (prefs): the routine as the PC sends it, and the whole session ----------
fun routineJson(r: Routine): JSONObject = JSONObject()
    .put("ok", true).put("hay", true).put("dia", r.day).put("plan", r.plan).put("nombre", r.name)
    .put("ejercicios", JSONArray().apply {
        r.exercises.forEach { e ->
            put(JSONObject().put("id", e.id).put("nombre", e.name).put("original", e.original)
                .put("descanso", e.rest).put("unidad", e.unit)
                .put("series", JSONArray().apply { e.sets.forEach { put(JSONObject().put("kg", it.kg).put("reps", it.reps)) } }))
        }
    })

/** [sent]: the PC already has it (gym/stats/reloj_sesiones.json). */
fun encodeSession(s: Session, sent: Boolean = false): String = JSONObject()
    .put("r", routineJson(s.routine)).put("s", s.start).put("e", s.end).put("i", s.exIdx).put("l", s.lastEx).put("sent", sent)
    .put("d", JSONArray().apply {
        s.done.forEach { l -> put(JSONArray().apply { l.forEach { put(setJson(it)) } }) }
    }).toString()

fun decodeSession(json: String): Pair<Session, Boolean>? = runCatching {
    val j = JSONObject(json)
    val r = parseRoutine(j.getJSONObject("r").toString()) ?: return null
    val d = j.optJSONArray("d") ?: JSONArray()
    val done = r.exercises.indices.map { i ->
        val l = d.optJSONArray(i) ?: JSONArray()
        (0 until l.length()).map { k -> setFrom(l.getJSONObject(k)) }
    }
    Session(r, j.optLong("s"), j.optLong("e"), done, j.optInt("i").coerceIn(0, r.exercises.size),
        j.optInt("l", -1).coerceIn(-1, r.exercises.size - 1)) to j.optBoolean("sent")
}.getOrNull()

/** Step for the +/- buttons: 1 kg on light weights, 2.5 kg on heavy ones. */
fun kgStep(kg: Double): Double = if (kg < 20) 1.0 else 2.5

/** "2 dic". */
fun fmtDay(t: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
    val d = java.time.Instant.ofEpochMilli(t).atZone(zone)
    val m = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")[d.monthValue - 1]
    return "${d.dayOfMonth} $m"
}

/** "3×10 · 31.8 kg" (the heaviest planned set). */
fun planText(e: Ex): String {
    val reps = e.sets.map { it.reps }.distinct()
    val top = e.sets.maxOfOrNull { it.kg } ?: 0.0
    return "${e.sets.size}×${if (reps.size == 1) reps[0].toString() else "${reps.min()}-${reps.max()}"} · ${fmtKg(top)} ${e.unit}"
}

/** "1:05". */
fun fmtClock(sec: Long): String = "%d:%02d".format(sec / 60, sec % 60)

// ---------- The week (to train without the PC) ----------
/** Today and the next 6 days from /api/gym/hoy; a day with no exercises is a rest day. */
fun parseWeek(json: String): List<Routine> = runCatching {
    val j = JSONObject(json)
    val plan = j.optString("plan")
    val a = j.optJSONArray("semana") ?: return emptyList()
    (0 until a.length()).map { i ->
        val d = a.getJSONObject(i)
        parseRoutine(JSONObject(d.toString()).put("ok", true).put("hay", true).put("plan", plan).toString())!!
    }
}.getOrDefault(emptyList())

fun weekJson(w: List<Routine>, cycle: Int = 7): String = JSONObject().put("plan", w.firstOrNull()?.plan.orEmpty()).put("ciclo", cycle)
    .put("semana", JSONArray().apply { w.forEach { put(routineJson(it)) } }).toString()

/** The routine for [day] (yyyyMMdd) in the saved week, if it's there. */
fun routineFor(week: List<Routine>, day: String): Routine? = week.firstOrNull { it.day == day }

/**
 * Without the PC for longer than the saved days: the plan repeats every [cycle] days, so the day
 * [cycle] after the first saved one is the same routine again (with the last weights it downloaded).
 */
fun routineLooped(week: List<Routine>, cycle: Int, day: String): Routine? {
    routineFor(week, day)?.let { return it }
    val first = week.firstOrNull() ?: return null
    if (cycle <= 0 || week.size < cycle) return null
    val f = java.time.format.DateTimeFormatter.BASIC_ISO_DATE
    val n = runCatching { java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.parse(first.day, f), java.time.LocalDate.parse(day, f)) }
        .getOrNull() ?: return null
    if (n < 0) return null
    return week[(n % cycle).toInt()].copy(day = day)
}

/** "20261203" → "jue 3 dic". */
fun fmtDayStr(day: String): String = runCatching {
    val d = java.time.LocalDate.parse(day, java.time.format.DateTimeFormatter.BASIC_ISO_DATE)
    val w = listOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")[d.dayOfWeek.value - 1]
    val m = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")[d.monthValue - 1]
    "$w ${d.dayOfMonth} $m"
}.getOrDefault(day)

fun parseCycle(json: String): Int = runCatching { JSONObject(json).optInt("ciclo", 7) }.getOrDefault(7)

// ---------- Order: do the exercises in any order (a machine is busy) ----------
/** All the planned sets of exercise [i] are done. */
fun isDone(s: Session, i: Int): Boolean =
    s.routine.exercises.getOrNull(i)?.let { s.done[i].size >= it.sets.size } ?: false

/** Jump to exercise [i] (any order). */
fun goTo(s: Session, i: Int): Session = s.copy(exIdx = i.coerceIn(0, s.routine.exercises.size))

/** The next exercise still pending after the current one (wrapping around); size = all done. */
fun nextPending(s: Session): Session {
    val n = s.routine.exercises.size
    val i = (1..n).map { (s.exIdx + it) % n }.firstOrNull { !isDone(s, it) } ?: n
    return s.copy(exIdx = i)
}

/** "3/3 ✓", "1 de 3", "Pendiente". */
fun progressText(s: Session, i: Int): String {
    val plan = s.routine.exercises[i].sets.size
    val n = s.done[i].size
    return when {
        n >= plan -> "$n/$plan ✓"
        n > 0 -> "$n de $plan"
        else -> "Pendiente"
    }
}

/** A number you typed or dictated: "70", "31,8", "31.8 kg" → 31.8 (null if there's none). */
fun parseNumber(text: CharSequence?): Double? =
    Regex("""\d+(?:[.,]\d+)?""").find(text ?: "")?.value?.replace(',', '.')?.toDoubleOrNull()
