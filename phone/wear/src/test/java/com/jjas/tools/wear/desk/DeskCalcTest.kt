package com.jjas.tools.wear.desk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class DeskCalcTest {
    // Trimmed copy of a real GET /api/state from monitor_cel.
    private val sample = """
    {"tipo":"estado","necesidades":{"saciedad":30.68,"animo":99.94,"energia":92},
     "durmiendo":false,"trabajando":true,"claude":true,"antigravityActivo":false,
     "uso":{"cinco":{"pct":18,"reinicio":1796110200000},"semana":{"pct":32,"reinicio":1796403600000},
            "modelo":"Opus 5.5"},
     "antigravity":{"modelos":[
        {"nombre":"Gemini · 5 h","grupo":"Gemini Models","ventana":"5h","restantePct":100,"usadoPct":0,"reinicio":1796122964000},
        {"nombre":"Gemini · Sem.","grupo":"Gemini Models","ventana":"weekly","restantePct":92,"usadoPct":8,"reinicio":1796414487000},
        {"nombre":"Claude y GPT · 5 h","grupo":"Claude and GPT models","ventana":"5h","usadoPct":50,"reinicio":0}]},
     "hoy":{"tokens":20981},"rutina":{"agua":3,"metaAgua":8},"claudeNecesita":null}
    """

    private val t0 = 1_000_000L
    private fun desk(claude: Boolean, ts: Long, needs: String? = null, needsTs: Long = 0, agy: Boolean = false) =
        parseDesk(sample, t0 + ts).copy(claude = claude, agy = agy, needs = needs, needsTs = needsTs)

    @Test
    fun parsesTheServerState() {
        val d = parseDesk(sample, 5)
        assertEquals(31, d.food)
        assertEquals(100, d.mood)
        assertEquals(92, d.energy)
        assertTrue(d.claude)
        assertEquals("Claude", d.who)
        assertNull(d.needs)
        assertEquals(18, d.claude5h!!.usedPct)
        assertEquals(32, d.claudeWeek!!.usedPct)
        assertEquals(0, d.gemini5h!!.usedPct) // the "Claude y GPT" group is ignored
        assertEquals(8, d.geminiWeek!!.usedPct)
        assertEquals(20981, d.tokensToday)
        assertEquals(3, d.water)
        assertEquals("Opus 5.5", d.model)
        // Once the renewal time passes, the window counts as whole again.
        assertEquals(100, parseDesk(sample, 1_796_110_200_001L).claude5h!!.freePct)
    }

    @Test
    fun parsesPermissionRequest() {
        val d = parseDesk(sample.replace("\"claudeNecesita\":null",
            "\"claudeNecesita\":{\"mensaje\":\"Claude needs your permission to use Bash\",\"ts\":77,\"quien\":\"Claude\"}"), 5)
        assertEquals("Claude needs your permission to use Bash", d.needs)
        assertEquals(77, d.needsTs)
    }

    @Test
    fun buzzesWhenATurnEnds() {
        var t = Track()
        var (ev, t1) = deskEvents(null, desk(true, 0), t); t = t1
        assertTrue(ev.isEmpty())
        deskEvents(desk(true, 0), desk(true, 60_000), t).also { ev = it.first; t = it.second }
        assertTrue(ev.isEmpty())
        deskEvents(desk(true, 60_000), desk(false, 125_000), t).also { ev = it.first; t = it.second }
        assertEquals(listOf(DeskEvent.Finished("Claude", 125_000)), ev)
        assertEquals("Trabajó 2 min", eventText(ev[0]).second)
        assertEquals(0, t.claudeSince)
    }

    @Test
    fun shortTurnsAreQuiet() {
        val (_, t) = deskEvents(null, desk(true, 0), Track())
        val (ev, _) = deskEvents(desk(true, 0), desk(false, 30_000), t)
        assertTrue(ev.isEmpty())
    }

    @Test
    fun permissionBuzzesOnce() {
        val a = desk(true, 0, needs = "", needsTs = 9)
        val (ev, t) = deskEvents(null, a, Track())
        assertEquals(listOf(DeskEvent.NeedsYou("")), ev)
        assertEquals("Revisa la PC", eventText(ev[0]).second)
        assertTrue(deskEvents(a, desk(true, 10_000, needs = "", needsTs = 9), t).first.isEmpty())
    }

    @Test
    fun formats() {
        assertEquals("40 s", fmtSpan(40_000))
        assertEquals("12 min", fmtSpan(12 * 60_000))
        assertEquals("1 h 05 min", fmtSpan(65 * 60_000))
        assertEquals("1.2 M", fmtTokens(1_234_567))
        assertEquals("350 k", fmtTokens(350_400))
        val day = 1_796_083_200_000L // a Tuesday 00:00 UTC
        assertEquals("Se renueva 14:30", fmtReset(day + (14 * 60 + 30) * 60_000L, day, ZoneOffset.UTC))
        assertEquals("Se renueva jue 3 09:00", fmtReset(day + 2 * 86_400_000L + 9 * 3_600_000L, day, ZoneOffset.UTC))
        // Quotas as what's left: amber and ⚠ at 25 % left, red at 10 %.
        assertEquals("62%", fmtFree(62))
        assertEquals("⚠ 25%", fmtFree(25))
        assertEquals(listOf(0, 1, 2), listOf(26, 25, 10).map { quotaLevel(it) })
        assertEquals(RED_ARGB, quotaArgb(5, CLAUDE_ARGB))
    }

    @Test
    fun permissionRequestBuzzesOnceWithButtons() {
        val withAsk = parseDesk(sample.replace("\"claudeNecesita\":null",
            "\"claudeNecesita\":null,\"permiso\":{\"id\":\"ab12\",\"herramienta\":\"Bash\"," +
                "\"resumen\":\"npm test\",\"proyecto\":\"tools\",\"ts\":5}"), t0)
        assertEquals(Permission("ab12", "Bash", "npm test", "tools", 5), withAsk.permission)
        val (ev, t) = deskEvents(null, withAsk, Track())
        assertEquals(listOf(DeskEvent.Ask(withAsk.permission!!)), ev)
        assertEquals("Claude pide: Bash" to "npm test", eventText(ev[0]))
        // ~6 s later the hook's "needs you" arrives for the same request: no second buzz.
        val later = withAsk.copy(ts = t0 + 6_000, needs = "Claude needs your permission", needsTs = 9)
        assertTrue(deskEvents(withAsk, later, t).first.isEmpty())
        // Answered: the request is gone and a new one would buzz again.
        val (_, t2) = deskEvents(later, later.copy(permission = null), t)
        assertEquals("", t2.askId)
    }

    @Test
    fun voiceJobsAndNoticesBuzzOnce() {
        fun withVoz(estado: String, aviso: String = "null") = parseDesk(sample.replace("\"claudeNecesita\":null",
            "\"claudeNecesita\":null,\"voz\":{\"trabajo\":{\"id\":\"j1\",\"modo\":\"pregunta\"," +
                "\"texto\":\"¿qué hace DeskRepo?\",\"repo\":\"tools\",\"estado\":\"$estado\"," +
                "\"respuesta\":\"Habla con la PC.\",\"inicio\":1,\"fin\":null}," +
                "\"aviso\":$aviso,\"repos\":[\"tools\",\"cel_minitor\"]}"), t0)
        val busy = withVoz("trabajando")
        assertTrue(busy.job!!.busy)
        assertEquals(listOf("tools", "cel_minitor"), busy.repos)
        var (ev, t) = deskEvents(null, busy, Track())
        assertTrue(ev.isEmpty())
        val done = withVoz("listo")
        deskEvents(busy, done, t).also { ev = it.first; t = it.second }
        assertEquals(listOf(DeskEvent.JobDone(done.job!!)), ev)
        assertEquals("Claude respondió" to "Habla con la PC.", eventText(ev[0]))
        assertTrue(deskEvents(done, done, t).first.isEmpty()) // only once
        // `avisa` from the terminal.
        val withNotice = withVoz("listo",
            "{\"id\":\"a1\",\"titulo\":\"npm test\",\"ok\":false,\"detalle\":\"Falló en 2 min\",\"ts\":3}")
        val (ev2, _) = deskEvents(done, withNotice, t)
        assertEquals("❌ npm test" to "Falló en 2 min", eventText(ev2.single()))
    }
}
