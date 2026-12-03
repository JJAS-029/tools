package com.jjas.tools.wear.koala

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KoalaCalcTest {
    private val h = 3_600_000L
    private fun day(ts: Long) = ts / (24 * h)

    private fun input(
        sleep: Int = 450, bike: Int = 0, hour: Double = 14.5, asleep: Boolean = false, pet: Int = 0,
    ) = DayInput(sleep, bike, asleep, hour, pet)

    @Test
    fun bikeTripsFeedIt() {
        assertEquals(listOf(30, 65, 100, 100), (0..3).map { bikeFood(it) })
        // Two rides and a good night: happy.
        val m = mirror(input(bike = 2))
        assertEquals(100, m.food)
        assertEquals(81, m.energy) // 100 - 7.5 h * 2.5
        assertEquals(Pose.HAPPY, m.pose)
    }

    @Test
    fun noRidesNoCommitsIsHungry() {
        val code = CodeInput(food = 0, mood = 60, energy = 80, who = null, needsYou = false)
        val m = mirror(input().copy(code = code))
        assertEquals(15, m.food) // half of 30 (no rides) + half of 0 (no commits)
        assertEquals(Pose.SAD, m.pose)
        assertEquals("Tengo hambre: ¡bici o commit!", m.text)
    }

    @Test
    fun commitsFeedItToo() {
        val code = CodeInput(food = 100, mood = 90, energy = 90, who = null, needsYou = false)
        assertEquals(65, mirror(input().copy(code = code)).food) // 30 and 100, half and half
    }

    @Test
    fun shortNightIsSleepy() {
        val m = mirror(input(sleep = 240, hour = 20.0, bike = 1)) // 4 h slept, 8 pm
        assertTrue(m.energy < 25)
        assertEquals("Tengo sueño", m.text)
    }

    @Test
    fun sleepsWithYou() {
        assertEquals(Pose.SLEEP, mirror(input(asleep = true)).pose)
    }

    @Test
    fun petsFade() {
        val t0 = 1_000_000_000L
        var (b, ts) = pet(0, 0, t0)
        assertEquals(10, b)
        repeat(5) { pet(b, ts, t0).also { b = it.first; ts = it.second } }
        assertEquals(PET_MAX, b)
        assertEquals(20, petBoostNow(b, ts, t0 + h)) // -10 per hour
        assertEquals(0, petBoostNow(b, ts, t0 + 4 * h))
    }

    @Test
    fun sleepTracking() {
        val night = 10 * 24 * h + 23 * h // 23:00
        var t = onSleepState(SleepTrack(), true, night, ::day)
        t = onSleepState(t, false, night + 4 * h, ::day) // wakes at 3:00
        assertEquals(240, t.nightMin)
        t = onSleepState(t, true, night + 4 * h + 10 * 60_000, ::day)
        t = onSleepState(t, false, night + 7 * h, ::day) // up at 6:00
        assertEquals(410, t.nightMin) // adds up on the same wake-up day
        // A 10-minute doze doesn't count.
        t = onSleepState(t, true, night + 9 * h, ::day)
        assertEquals(410, onSleepState(t, false, night + 9 * h + 10 * 60_000, ::day).nightMin)
        assertEquals("6 h 50 min", fmtSleep(410))
    }

    @Test
    fun worksWithYourAgents() {
        val code = CodeInput(50, 50, 50, who = "Claude", needsYou = false)
        val m = mirror(input().copy(code = code))
        assertEquals(Pose.WORK, m.pose)
        assertEquals("Programando con Claude", m.text)
        assertEquals("¡Claude te necesita!", mirror(input().copy(code = code.copy(needsYou = true))).text)
        assertEquals(Pose.SLEEP, mirror(input(asleep = true).copy(code = code)).pose)
    }
}
