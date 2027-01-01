package com.jjas.tools.phone.brief

import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherCodeTest {
    @Test fun metNoSymbolsBecomeWmoCodes() {
        assertEquals(0, Brief.wmo("clearsky_night"))
        assertEquals(2, Brief.wmo("partlycloudy_day"))
        assertEquals(3, Brief.wmo("cloudy"))
        assertEquals(80, Brief.wmo("lightrainshowers_day"))
        assertEquals(65, Brief.wmo("heavyrain"))
        assertEquals(95, Brief.wmo("rainandthunder"))
        assertEquals(null, Brief.wmo(null))
    }
}
