package com.jjas.tools.wear.koala

import kotlin.math.max
import kotlin.math.min

/**
 * Mirror Koala: its needs come from YOUR day (steps, sleep, bike), not from
 * buttons. It looks after itself as long as you look after yourself.
 * No Android imports (JUnit).
 */
private const val HOUR_MS = 3_600_000.0
const val MIN_NAP_MS = 20 * 60_000L // shorter "asleep" stretches don't count
const val SLEEP_GOAL_MIN = 450 // 7.5 h

enum class Pose { SLEEP, SAD, HAPPY, IDLE, WORK }

/** Your day, as the watch measured it. */
data class DayInput(
    val steps: Long, // today's steps (-1 = no data yet)
    val stepGoal: Int,
    val sleepMin: Int, // minutes slept last night (-1 = unknown)
    val bikeToday: Int, // bike trips logged today
    val asleepNow: Boolean,
    val hour: Double, // local time of day, 0..24
    val petBoost: Int, // current boost from pets (already decayed)
    val code: CodeInput? = null, // your PC (null = not reachable lately)
)

/**
 * Your coding day, from the PC Koala (monitor_cel): commits feed it, the AI
 * quotas left give it energy, and it knows if an agent is working.
 */
data class CodeInput(
    val food: Int,
    val mood: Int,
    val energy: Int,
    val who: String?, // agent working now ("Claude", "Antigravity"...)
    val needsYou: Boolean, // Claude is waiting for your permission
)

/** Weight of the coding half in each need (the body weighs the rest). */
const val CODE_WEIGHT = 0.35

data class Mirror(
    val food: Int,
    val energy: Int,
    val mood: Int,
    val pose: Pose,
    val text: String,
)

private fun clamp(v: Double) = max(0, min(100, Math.round(v).toInt()))

/** Steps you "should" have by this hour to reach the goal (waking day 7:00-22:00). */
fun expectedSteps(goal: Int, hour: Double): Double = goal * ((hour - 7.0) / 15.0).coerceIn(0.1, 1.0)

private fun blend(body: Int, code: Int?) =
    if (code == null) body else clamp(body * (1 - CODE_WEIGHT) + code * CODE_WEIGHT)

fun mirror(d: DayInput): Mirror {
    val steps = max(0L, d.steps)
    val bodyFood = clamp(steps / expectedSteps(d.stepGoal, d.hour) * 100)
    val sleepScore = if (d.sleepMin < 0) 70.0 else min(100.0, d.sleepMin * 100.0 / SLEEP_GOAL_MIN)
    val drain = (d.hour - 7.0).coerceIn(0.0, 16.0) * 2.5 // the day wears it out
    val bodyEnergy = clamp(sleepScore - drain)
    val bodyMood = clamp(
        40.0 + d.bikeToday * 20 + d.petBoost +
            (if (steps >= d.stepGoal) 20 else 0) + (if (bodyFood >= 80) 10 else 0)
    )
    val c = d.code
    // Without step data yet, the body doesn't pull the needs down.
    val food = if (d.steps < 0 && c != null) c.food else blend(bodyFood, c?.food)
    val energy = blend(bodyEnergy, c?.energy)
    val mood = blend(bodyMood, c?.mood)
    val (pose, text) = when {
        d.asleepNow -> Pose.SLEEP to "Durmiendo contigo"
        c?.needsYou == true -> Pose.WORK to "¡Claude te necesita!"
        c?.who != null -> Pose.WORK to "Programando con ${c.who}"
        d.steps < 0 -> Pose.IDLE to "Conociéndote..."
        energy < 25 -> Pose.SAD to "Tengo sueño"
        food < 30 -> Pose.SAD to "Tengo hambre: ¡camina!"
        mood < 30 -> Pose.SAD to "¿Salimos en bici?"
        food >= 75 && mood >= 70 && energy >= 45 -> Pose.HAPPY to "¡Vamos muy bien hoy!"
        else -> Pose.IDLE to "Experimentando"
    }
    return Mirror(food, energy, mood, pose, text)
}

// ---------- Pets (small boost that fades: 10 points per hour) ----------
const val PET_STEP = 10
const val PET_MAX = 30

fun petBoostNow(boost: Int, boostTs: Long, now: Long): Int {
    if (boost <= 0 || boostTs == 0L) return 0
    val faded = ((now - boostTs) / HOUR_MS * 10).toInt()
    return max(0, boost - faded)
}

/** New (boost, ts) after a pet. */
fun pet(boost: Int, boostTs: Long, now: Long): Pair<Int, Long> =
    min(PET_MAX, petBoostNow(boost, boostTs, now) + PET_STEP) to now

// ---------- Sleep from the watch's "asleep / awake" states ----------
data class SleepTrack(
    val asleepSince: Long = 0, // 0 = awake
    val nightMin: Int = -1, // minutes slept, attributed to the day you woke up
    val nightDay: Long = -1, // epoch day of that wake-up
)

/**
 * Feeds a state change. [dayOf] turns a timestamp into a local epoch day.
 * Stretches shorter than 20 min are ignored; several stretches on the same
 * wake-up day add up (waking at 3 am and falling asleep again).
 */
fun onSleepState(t: SleepTrack, asleep: Boolean, ts: Long, dayOf: (Long) -> Long): SleepTrack {
    if (asleep) return if (t.asleepSince == 0L) t.copy(asleepSince = ts) else t
    if (t.asleepSince == 0L) return t
    val dur = ts - t.asleepSince
    if (dur < MIN_NAP_MS) return t.copy(asleepSince = 0)
    val day = dayOf(ts)
    val mins = (dur / 60_000).toInt()
    val total = if (t.nightDay == day && t.nightMin > 0) t.nightMin + mins else mins
    return SleepTrack(asleepSince = 0, nightMin = total, nightDay = day)
}

/** "6 h 40 min". */
fun fmtSleep(min: Int): String = if (min < 60) "$min min" else "${min / 60} h ${min % 60} min"

/** "8,000" (thousands separator, no Locale surprises). */
fun fmtSteps(n: Long): String = "%,d".format(n)

// ---------- Steps from the watch's hardware counter (Health Services shares 0 on Galaxy) ----------
/**
 * TYPE_STEP_COUNTER counts since the watch booted. We keep the last reading and add
 * the difference to the day of each reading; a smaller value means the watch rebooted.
 */
data class StepTrack(
    val day: Long = -1, // local epoch day of [today]
    val today: Long = 0,
    val last: Long = -1, // last counter value (-1 = never read)
)

/** [bootDay] = day the watch started: if it's today, the whole counter is today's steps. */
fun onCounter(t: StepTrack, counter: Long, day: Long, bootDay: Long = -1): StepTrack {
    val delta = when {
        t.last < 0 -> if (bootDay == day) counter else 0L // first reading: a baseline (or all, if booted today)
        counter >= t.last -> counter - t.last
        else -> counter // rebooted: the counter started again from 0
    }
    val base = if (day == t.day) t.today else 0L
    return StepTrack(day, base + delta, counter)
}
