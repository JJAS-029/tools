package com.jjas.tools.wear.koala

import kotlin.math.max
import kotlin.math.min

/**
 * Koala tamagotchi state machine (no Android imports, tested with JUnit).
 * Ported from the Fit 3 version (common/koalacalc.js).
 */
private const val HOUR_MS = 3_600_000.0
const val STEPS_PER_LEAF = 500
const val MAX_LEAVES = 20

data class Koala(
    val food: Int = 80,
    val mood: Int = 80,
    val energy: Int = 80,
    val sleeping: Boolean = false,
    val lastTs: Long = 0,
    val lastSteps: Long = 0, // step counter reading already turned into leaves
    val lastBikeTrips: Int = -1, // -1 = not synced yet (don't reward old trips)
    val leaves: Int = 3,
)

enum class Pose { SLEEP, SAD, HAPPY, IDLE }

data class Mood(val pose: Pose, val text: String)

private fun clamp(v: Double) = max(0, min(100, Math.round(v).toInt()))

/** Advances the needs by the time since lastTs (works with the app closed). */
fun tickKoala(k: Koala, now: Long): Koala {
    if (k.lastTs == 0L || now <= k.lastTs) return k.copy(lastTs = now)
    val hrs = min(48.0, (now - k.lastTs) / HOUR_MS)
    return if (k.sleeping) {
        val energy = clamp(k.energy + hrs * 18)
        k.copy(
            energy = energy,
            food = clamp(k.food - hrs * 2),
            mood = clamp(k.mood - hrs * 1),
            sleeping = energy < 100,
            lastTs = now,
        )
    } else {
        k.copy(
            food = clamp(k.food - hrs * 4.5),
            mood = clamp(k.mood - hrs * 3.5),
            energy = clamp(k.energy - hrs * 2.5),
            lastTs = now,
        )
    }
}

/**
 * Turns new steps into eucalyptus leaves (1 per 500). [steps] is the watch's step
 * counter, which only resets on reboot: a lower value starts counting again.
 */
fun syncSteps(k: Koala, steps: Long): Pair<Koala, Int> {
    val s = max(0L, steps)
    if (k.lastSteps in 1 until s) {
        val gained = ((s - k.lastSteps) / STEPS_PER_LEAF).toInt()
        if (gained > 0) {
            return k.copy(
                leaves = min(MAX_LEAVES, k.leaves + gained),
                lastSteps = k.lastSteps + gained.toLong() * STEPS_PER_LEAF,
            ) to gained
        }
    } else if (k.lastSteps == 0L || s < k.lastSteps) {
        return k.copy(lastSteps = s) to 0 // first reading or reboot
    }
    return k to 0
}

/** New bike trips logged in Baterías cheer the Koala up (+20 mood each). */
fun syncBikeTrips(k: Koala, totalTrips: Int): Pair<Koala, Int> {
    val c = max(0, totalTrips)
    if (k.lastBikeTrips < 0 || c < k.lastBikeTrips) return k.copy(lastBikeTrips = c) to 0
    val diff = c - k.lastBikeTrips
    if (diff == 0) return k to 0
    return k.copy(mood = clamp(k.mood + diff * 20.0), lastBikeTrips = c) to diff
}

fun actFeed(k: Koala) = k.copy(
    sleeping = false,
    food = clamp(k.food + 25.0),
    mood = clamp(k.mood + 5.0),
    leaves = max(0, k.leaves - 1),
)

fun actPlay(k: Koala) = k.copy(
    sleeping = false,
    mood = clamp(k.mood + 25.0),
    energy = clamp(k.energy - 10.0),
    food = clamp(k.food - 5.0),
)

fun actPet(k: Koala) = k.copy(sleeping = false, mood = clamp(k.mood + 15.0))

fun actToggleSleep(k: Koala) = k.copy(sleeping = !k.sleeping)

fun koalaMood(k: Koala): Mood = when {
    k.sleeping -> Mood(Pose.SLEEP, "Durmiendo Zzz...")
    k.food < 25 -> Mood(Pose.SAD, "Tengo hambre")
    k.energy < 20 -> Mood(Pose.SAD, "Tengo sueño")
    k.mood < 25 -> Mood(Pose.SAD, "Quiero jugar")
    k.food >= 75 && k.mood >= 75 && k.energy >= 50 -> Mood(Pose.HAPPY, "¡Koala feliz!")
    else -> Mood(Pose.IDLE, "Experimentando")
}

/** Steps left for the next leaf. */
fun stepsToNextLeaf(k: Koala, steps: Long): Int =
    if (k.lastSteps <= 0 || steps < k.lastSteps) STEPS_PER_LEAF
    else STEPS_PER_LEAF - ((steps - k.lastSteps) % STEPS_PER_LEAF).toInt()
