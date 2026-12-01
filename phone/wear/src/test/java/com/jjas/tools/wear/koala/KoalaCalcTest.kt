package com.jjas.tools.wear.koala

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Same cases as scripts/test_koalacalc.mjs, plus the Wear OS step counter. */
class KoalaCalcTest {
    private val h = 3_600_000L
    private val t0 = 1_700_000_000_000L

    @Test
    fun lifeCycle() {
        var k = Koala(lastTs = t0)
        assertEquals(Pose.HAPPY, koalaMood(k).pose)

        k = tickKoala(k, t0 + 10 * h) // 10 h awake
        assertEquals(35, k.food)
        assertEquals(45, k.mood)
        assertEquals(55, k.energy)
        assertEquals(Pose.IDLE, koalaMood(k).pose)

        k = actFeed(k)
        assertEquals(60, k.food)
        assertEquals(2, k.leaves)
        k = actPlay(k)
        assertEquals(75, k.mood)
        assertEquals(45, k.energy)

        k = actToggleSleep(k)
        assertTrue(k.sleeping)
        assertEquals(Pose.SLEEP, koalaMood(k).pose)
        k = tickKoala(k, t0 + 14 * h) // +4 h * 18 -> 100, wakes up
        assertEquals(100, k.energy)
        assertFalse(k.sleeping)
    }

    @Test
    fun stepsGiveLeaves() {
        var k = Koala(leaves = 2)
        k = syncSteps(k, 1000).first // first reading only sets the base
        val (k2, gained) = syncSteps(k, 2100)
        assertEquals(2, gained)
        assertEquals(4, k2.leaves)
        assertEquals(400, stepsToNextLeaf(k2, 2100))
        // Reboot: the counter goes back to 0 and starts again.
        assertEquals(50L, syncSteps(k2, 50).first.lastSteps)
    }

    @Test
    fun bikeTripsCheerUp() {
        var k = Koala(mood = 50)
        k = syncBikeTrips(k, 7).first // first sync: old trips don't count
        assertEquals(50, k.mood)
        val (k2, diff) = syncBikeTrips(k, 8)
        assertEquals(1, diff)
        assertEquals(70, k2.mood)
    }
}
