package com.jjas.tools.wear.koala

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KoalaCalcTest {
    private val h = 3_600_000L
    private fun day(ts: Long) = ts / (24 * h)

    private fun input(
        steps: Long = 4000, sleep: Int = 450, bike: Int = 0, hour: Double = 14.5,
        asleep: Boolean = false, pet: Int = 0,
    ) = DayInput(steps, 8000, sleep, bike, asleep, hour, pet)

    @Test
    fun onTrackDayIsHappy() {
        // 14:30 -> half the waking day -> 4,000 of 8,000 is right on pace.
        val m = mirror(input(steps = 4000, bike = 1))
        assertEquals(100, m.food)
        assertEquals(81, m.energy) // 100 - 7.5 h * 2.5
        assertEquals(Pose.HAPPY, m.pose)
    }

    @Test
    fun lazyMorningIsHungry() {
        val m = mirror(input(steps = 300, hour = 13.0))
        assertTrue(m.food < 30)
        assertEquals(Pose.SAD, m.pose)
        assertEquals("Tengo hambre: ¡camina!", m.text)
    }

    @Test
    fun shortNightIsSleepy() {
        val m = mirror(input(sleep = 240, hour = 20.0)) // 4 h slept, 8 pm
        assertTrue(m.energy < 25)
        assertEquals("Tengo sueño", m.text)
    }

    @Test
    fun sleepsWithYou() {
        assertEquals(Pose.SLEEP, mirror(input(asleep = true)).pose)
        assertEquals(Pose.IDLE, mirror(input(steps = -1)).pose) // no data yet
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
    fun codeHalfBlendsIn() {
        val body = mirror(input(steps = 4000, bike = 1))
        val code = CodeInput(food = 0, mood = 100, energy = 100, who = null, needsYou = false)
        val m = mirror(input(steps = 4000, bike = 1).copy(code = code))
        assertEquals(65, m.food) // 100 body, 0 commits -> 65/35
        assertTrue(m.energy > body.energy)
        // No steps yet: the PC alone feeds it.
        assertEquals(40, mirror(input(steps = -1).copy(code = code.copy(food = 40))).food)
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

    @Test
    fun hardwareStepCounter() {
        var t = onCounter(StepTrack(), 50_000, 10) // first reading: baseline only
        assertEquals(0, t.today)
        t = onCounter(t, 50_800, 10)
        assertEquals(800, t.today)
        t = onCounter(t, 300, 10) // the watch rebooted: counter from 0
        assertEquals(1_100, t.today)
        t = onCounter(t, 500, 11) // new day starts from what happened since
        assertEquals(200, t.today)
        assertEquals(11, t.day)
        // First reading on the day the watch booted: all of the counter is today's.
        assertEquals(4_000, onCounter(StepTrack(), 4_000, 12, bootDay = 12).today)
    }
}
