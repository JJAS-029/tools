package com.jjas.tools.wear.gym

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class GymCalcTest {
    // Trimmed copy of /api/gym/hoy from monitor_cel.
    private val json = """
    {"ok":true,"hay":true,"dia":"20261202","plan":"Plan V3 Recomp","nombre":"Miércoles: Homb",
     "ejercicios":[
       {"id":"act_7b","nombre":"Press hombro máquina","original":"器械推肩","descanso":120,"unidad":"kg",
        "series":[{"kg":31.8,"reps":10},{"kg":31.8,"reps":10},{"kg":31.8,"reps":8}]},
       {"id":"act_la","nombre":"Laterales","original":"哑铃侧平举","descanso":60,"unidad":"kg",
        "series":[{"kg":18,"reps":13},{"kg":18,"reps":13}]}]}
    """

    @Test
    fun parsesTodaysRoutine() {
        val r = parseRoutine(json)!!
        assertEquals("Miércoles: Homb", r.name)
        assertEquals(2, r.exercises.size)
        assertEquals("Press hombro máquina", r.exercises[0].name)
        assertEquals(120, r.exercises[0].rest)
        assertEquals(GSet(31.8, 8), r.exercises[0].sets[2])
        assertNull(parseRoutine("""{"ok":true,"hay":false}"""))
    }

    @Test
    fun sessionFollowsThePlanAndSummarizes() {
        var s = Session(parseRoutine(json)!!, start = 0)
        assertEquals(GSet(31.8, 10), s.nextSet())
        s = logSet(s, GSet(31.8, 10))
        s = logSet(s, GSet(31.8, 10))
        s = logSet(s, GSet(31.8, 8))
        assertEquals(4, s.setNumber())
        assertEquals(GSet(31.8, 8), s.nextSet()) // beyond the plan: repeat the last one
        val heavier = logSet(nextExercise(s), GSet(20.0, 13))
        assertEquals(GSet(20.0, 13), heavier.nextSet()) // keeps the weight you raised
        s = nextExercise(s)
        s = logSet(s, GSet(20.0, 12)) // heavier than planned
        s = undoSet(s)
        s = logSet(s, GSet(20.0, 11))
        s = finish(s, 48 * 60_000L)
        val sum = summary(s)
        assertEquals("2 series de 31.8×10 · 31.8×8", sum[0].sets)
        assertFalse(sum[0].changed)
        assertEquals("20×11", sum[1].sets)
        assertTrue(sum[1].changed)
        assertEquals("00:00 → 00:48 (48 min)", fmtSpan(s.start, s.end, ZoneOffset.UTC))
        assertTrue(sessionJson(s).contains("\"reps\":11"))
    }

    @Test
    fun formatsWeights() {
        assertEquals("31.8", fmtKg(31.8))
        assertEquals("18", fmtKg(18.0))
        assertEquals("19.31", fmtKg(19.31))
    }

    @Test
    fun sessionSurvivesSaving() {
        var s = Session(parseRoutine(json)!!, start = 5)
        s = nextExercise(logSet(s, GSet(30.0, 9)))
        val (back, sent) = decodeSession(encodeSession(s, sent = true))!!
        assertEquals(s, back)
        assertTrue(sent)
        assertEquals("3×8-10 · 31.8 kg", planText(s.routine.exercises[0]))
        assertEquals("2 dic", fmtDay(1_764_633_600_000, ZoneOffset.UTC))
        assertEquals("1:05", fmtClock(65))
    }

    @Test
    fun weekWorksOffline() {
        val wk = """{"ok":true,"hay":true,"plan":"Plan V3","semana":[
          {"dia":"20261202","nombre":"Miércoles: Homb","ejercicios":[{"id":"a","nombre":"Press","series":[{"kg":30,"reps":10}]}]},
          {"dia":"20261205","nombre":"","ejercicios":[]}]}"""
        val w = parseWeek(wk)
        assertEquals(2, w.size)
        assertEquals("Plan V3", w[0].plan)
        assertTrue(routineFor(w, "20261205")!!.exercises.isEmpty()) // rest day
        assertNull(routineFor(w, "20261210"))
        assertEquals(w, parseWeek(weekJson(w)))
        assertEquals("jue 3 dic", fmtDayStr("20261203"))
    }

    @Test
    fun cycleRepeatsWithoutThePc() {
        val days = (2..8).map { d -> Routine("202612%02d".format(d), "P", if (d in 5..6) "" else "D$d", emptyList()) }
        assertEquals("D2", routineLooped(days, 7, "20261209")!!.name) // a week later: same as the 2nd
        assertEquals("20261209", routineLooped(days, 7, "20261209")!!.day)
        assertEquals("D4", routineLooped(days, 7, "20270108")!!.name) // a month later (37 days = 5 cycles + 2)
        assertEquals("D3", routineLooped(days, 7, "20261203")!!.name)
        assertNull(routineLooped(days, 7, "20261201")) // before the saved week
        assertNull(routineLooped(days.take(5), 7, "20261210")) // incomplete cycle: don't guess
        assertEquals(7, parseCycle(weekJson(days)))
    }

    @Test
    fun poundsAndKilos() {
        assertEquals(31.75, lbToKg(70.0), 0.0)
        assertEquals(70.0, kgToLb(31.8), 0.0)
        assertEquals(39.5, kgToLb(18.0), 0.0) // 39.68 → nearest half pound
        var s = Session(parseRoutine(json)!!, start = 0)
        repeat(3) { s = logSet(s, GSet(lbToKg(70.0), s.nextSet()!!.reps, lb = 70.0)) }
        assertEquals(70.0, s.done[0][1].lb!!, 0.0)
        val l = summary(s)[0]
        assertFalse(l.changed) // 70 lb = 31.75 kg counts as the plan's 31.8
        assertEquals("2 series de 31.75×10 (70 lb) · 31.75×8 (70 lb)", l.sets)
        assertEquals(s, decodeSession(encodeSession(s))!!.first) // pounds survive saving
        assertTrue(sessionJson(s).contains("\"lb\":70"))
    }

    @Test
    fun anyOrderAndTypedWeights() {
        // Three exercises: do the 3rd first (the 1st machine is busy), then the 1st.
        val r = parseRoutine(json)!!.let { it.copy(exercises = it.exercises + it.exercises[1].copy(id = "c", name = "Curl")) }
        var s = goTo(Session(r, start = 0), 2)
        repeat(2) { s = logSet(s, GSet(18.0, 13)) } // Laterales: 2 planned sets
        assertTrue(isDone(s, 2))
        s = nextPending(s) // wraps around to the 1st, not past the end
        assertEquals(0, s.exIdx)
        repeat(3) { s = logSet(s, s.nextSet()!!) }
        s = nextPending(s) // skips the done 3rd
        assertEquals(1, s.exIdx)
        assertEquals("Pendiente", progressText(s, 1))
        assertEquals("2/2 ✓", progressText(s, 2))
        s = logSet(s, GSet(18.0, 13))
        assertEquals("1 de 2", progressText(s, 1))
        s = logSet(s, GSet(18.0, 13))
        assertEquals(3, nextPending(s).exIdx) // all done
        assertEquals(31.8, parseNumber("31,8 kg")!!, 0.0)
        assertEquals(70.0, parseNumber("70")!!, 0.0)
        assertNull(parseNumber("setenta"))
    }

    @Test
    fun undoWorksAfterMovingOn() {
        var s = Session(parseRoutine(json)!!, start = 0)
        repeat(3) { s = logSet(s, s.nextSet()!!) }
        s = nextPending(s) // the last set moved it to Laterales
        assertEquals(1, s.exIdx)
        assertEquals(0, undoTarget(s)) // «Deshacer» still points to the press
        s = undoLast(s)
        assertEquals(0, s.exIdx) // back to it
        assertEquals(2, s.done[0].size)
        assertEquals(s, decodeSession(encodeSession(s))!!.first) // lastEx survives saving
        assertNull(undoTarget(Session(parseRoutine(json)!!, start = 0))) // nothing to undo yet
    }

    @Test
    fun bodyWeightReadsAsReps() {
        assertEquals("10 reps · 9 reps", grouped(listOf(GSet(0.0, 10), GSet(0.0, 9))))
        assertEquals("2 series de 10 reps", grouped(listOf(GSet(0.0, 10), GSet(0.0, 10))))
    }
}
