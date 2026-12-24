package app.smradio.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sky picture of a WMO weather code and how much frost or fog the glass gets. */
class WeatherTest {
    @Test fun `weather codes become the few pictures of a clock display`() {
        assertEquals(Sky.CLEAR, WeatherCodes.sky(0))
        assertEquals(Sky.PARTLY, WeatherCodes.sky(2))
        assertEquals(Sky.CLOUDY, WeatherCodes.sky(3))
        assertEquals(Sky.FOG, WeatherCodes.sky(45))
        assertEquals(Sky.DRIZZLE, WeatherCodes.sky(53))
        assertEquals(Sky.RAIN, WeatherCodes.sky(81))
        assertEquals(Sky.SLEET, WeatherCodes.sky(66))
        assertEquals(Sky.SNOW, WeatherCodes.sky(73))
        assertEquals(Sky.STORM, WeatherCodes.sky(95))
        assertEquals(Sky.CLOUDY, WeatherCodes.sky(1234))
    }

    @Test fun `no frost above zero, a little at zero, the whole glass at minus ten`() {
        assertEquals(0f, Glass.of(3.0, 50, Sky.CLEAR, false).frost)
        val atZero = Glass.of(0.0, 50, Sky.CLEAR, false).frost
        assertTrue(atZero in 0.1f..0.2f)
        assertEquals(1f, Glass.of(-10.0, 50, Sky.CLEAR, false).frost)
        assertEquals(1f, Glass.of(-25.0, 50, Sky.CLEAR, false).frost)
        assertTrue(Glass.of(-5.0, 50, Sky.CLEAR, false).frost in 0.5f..0.7f)
    }

    @Test fun `fog, damp air or rain lately mist the glass, dry clear weather does not`() {
        assertEquals(0f, Glass.of(15.0, 50, Sky.CLEAR, false).fog)
        assertTrue(Glass.of(15.0, 50, Sky.FOG, false).fog >= 0.7f)
        assertTrue(Glass.of(15.0, 97, Sky.CLOUDY, false).fog > 0.5f)
        assertTrue(Glass.of(15.0, 60, Sky.CLOUDY, true).fog >= 0.3f)
    }

    @Test fun `where the glass is frozen it does not also mist`() {
        val g = Glass.of(-12.0, 98, Sky.FOG, true)
        assertEquals(1f, g.frost)
        assertEquals(0f, g.fog)
    }

    @Test fun `the update interval moves by five minutes between five and sixty`() {
        assertEquals(20, WeatherInterval.step(15, +5))
        assertEquals(5, WeatherInterval.step(5, -5))
        assertEquals(60, WeatherInterval.step(60, +5))
        assertEquals(15, WeatherInterval.DEFAULT_MIN)
    }

    @Test fun `every weather code Open-Meteo sends has its picture`() {
        val expected = mapOf(
            Sky.CLEAR to listOf(0), Sky.PARTLY to listOf(1, 2), Sky.CLOUDY to listOf(3), Sky.FOG to listOf(45, 48),
            Sky.DRIZZLE to listOf(51, 53, 55), Sky.SLEET to listOf(56, 57, 66, 67), Sky.RAIN to listOf(61, 63, 65, 80, 81, 82),
            Sky.SNOW to listOf(71, 73, 75, 77, 85, 86), Sky.STORM to listOf(95, 96, 99),
        )
        for ((sky, codes) in expected) for (c in codes) assertEquals("code $c", sky, WeatherCodes.sky(c))
    }

    @Test fun `the glass follows the weather now and the hand-set test weather the same way`() {
        assertEquals(Glass.of(-5.0, 90, Sky.SNOW, true, Fall.of(71)), Glass.of(WeatherNow(-5.0, 90, 71, isDay = true, wetLately = true)))
        assertEquals(Glass.of(2.0, 60, Sky.FOG, false), Glass.of(TestWeather(2.0, 60, fog = true)))
        assertEquals(Glass.of(2.0, 60, Sky.CLOUDY, false), Glass.of(TestWeather(2.0, 60, fog = false)))
    }
}
