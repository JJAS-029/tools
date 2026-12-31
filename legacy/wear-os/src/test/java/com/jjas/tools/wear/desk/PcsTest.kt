package com.jjas.tools.wear.desk

import org.junit.Assert.assertEquals
import org.junit.Test

class PcsTest {
    private val casa = Pc("iMaps", "http://192.168.11.135:4747", "abcdefgh")
    private val trabajo = Pc("OFICINA-07", "http://10.0.0.20:4747", "qrstuvwx")

    @Test
    fun foundServerGoesToTheRightPc() {
        val pcs = listOf(casa, trabajo)
        assertEquals(0, placeFound(pcs, 1, "iMaps")) // home PC with a new IP
        assertEquals(1, placeFound(pcs, 0, "oficina-07")) // name match ignores case
        assertEquals(-1, placeFound(pcs, 0, "LAPTOP")) // a new PC
        // A PC saved before names existed takes the first name it sees.
        assertEquals(0, placeFound(listOf(casa.copy(host = "")), 0, "iMaps"))
    }

    @Test
    fun pcsSurviveJson() {
        val pcs = listOf(casa, trabajo)
        assertEquals(pcs, pcsFromJson(pcsToJson(pcs)))
        assertEquals(emptyList<Pc>(), pcsFromJson(null))
        assertEquals("192.168.1.5", Pc("", "http://192.168.1.5:4747", "").label)
    }
}
