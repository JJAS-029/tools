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

    @Test fun keypadKeys() {
        fun type(keys: String) = keys.fold("") { e, c -> press(e, c.toString()) }
        org.junit.Assert.assertEquals("12.5", type("12..5"))
        org.junit.Assert.assertEquals("10.55", type("10.555"))
        org.junit.Assert.assertEquals("10+5", type("10+-5"))
        org.junit.Assert.assertEquals("", type("+"))
        org.junit.Assert.assertEquals("1.5+2.25", type("1.5+2.25"))
        org.junit.Assert.assertEquals("1", press("12", "⌫"))
    }
}
