package com.jjas.tools.phone.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EvalTest {
    @Test fun keypadMath() {
        assertEquals(8750L, evalCents("87.5"))
        assertEquals(15550L, evalCents("120+35.50"))
        assertEquals(14550L, evalCents("120+35.5-10"))
        assertEquals(5L, evalCents(".05"))
        assertNull(evalCents(""))
        assertNull(evalCents("1.2.3"))
    }
}
