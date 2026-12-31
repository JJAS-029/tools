package com.jjas.tools.wear.battery

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Bici Kit: maintenance by real km (the odometer adds up every ride and trip) and a
 * pre-ride checklist that resets every day. Pure logic, no Android (JUnit).
 */
data class Part(val id: String, val name: String, val every: Int, val lastKm: Double = 0.0)

/** Same parts and intervals as the Fit 3 version. */
fun defaultParts() = listOf(
    Part("tires", "Aire llantas", 100),
    Part("chain", "Lubricar cadena", 300),
    Part("brakes", "Revisar frenos", 1000),
    Part("service", "Servicio general", 2500),
)

val CHECK_ITEMS = listOf("Casco", "Luces", "Llantas", "Batería bici", "Candado")

data class PartState(
    val used: Double, // km since the last service
    val left: Double, // km to the next one (negative = overdue)
    val wear: Int, // 0..100+ (% of the interval used)
    val due: Boolean,
)

fun partState(p: Part, odoKm: Double): PartState {
    val used = max(0.0, odoKm - p.lastKm)
    val left = p.every - used
    return PartState(round1(used), round1(left), (used * 100 / p.every).roundToInt(), left <= 0)
}

/** Parts that became due between two odometer readings (to warn once, after a ride). */
fun newlyDue(parts: List<Part>, before: Double, after: Double): List<Part> =
    parts.filter { !partState(it, before).due && partState(it, after).due }

/** Marks a part as just serviced at the current odometer. */
fun serviced(parts: List<Part>, id: String, odoKm: Double): List<Part> =
    parts.map { if (it.id == id) it.copy(lastKm = odoKm) else it }

/** "Faltan 40 km", "Toca ya", "Pasado por 12 km". */
fun fmtLeft(s: PartState): String = when {
    s.left > 0 -> "Faltan ${fmtKm(s.left)} km"
    s.left > -1 -> "Toca ya"
    else -> "Pasado por ${fmtKm(-s.left)} km"
}

/** Checklist for today: a new day starts empty. */
fun checksFor(day: Long, savedDay: Long, saved: Set<Int>): Set<Int> = if (day == savedDay) saved else emptySet()
