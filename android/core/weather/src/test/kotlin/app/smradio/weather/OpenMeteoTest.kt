package app.smradio.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Answers of Open-Meteo (forecast and city search), read without the network. */
class OpenMeteoTest {
    private val forecast = """
        {"current":{"time":"2026-12-02T16:30","temperature_2m":-4.6,"relative_humidity_2m":81,"weather_code":71,"is_day":1,"precipitation":0.0},
         "hourly":{"time":["2026-12-02T14:00","2026-12-02T15:00","2026-12-02T16:00","2026-12-03T03:00","2026-12-03T09:00","2026-12-03T15:00","2026-12-03T21:00"],
                   "temperature_2m":[-3.0,-3.5,-4.0,-9.1,-6.2,-1.4,-5.0],
                   "weather_code":[3,71,71,0,2,3,61],
                   "precipitation":[0.0,0.4,0.2,0.0,0.0,0.0,1.2],
                   "precipitation_probability":[10,60,70,0,5,20,80]}}
    """.trimIndent()

    @Test fun `the current weather and whether it rained or snowed in the last hours`() {
        val w = OpenMeteo.parseForecast(forecast, timeMs = 1)
        assertEquals(-4.6, w.now.tempC, 0.001)
        assertEquals(81, w.now.humidity)
        assertEquals(71, w.now.code)
        assertTrue(w.now.isDay)
        assertTrue(w.now.wetLately)
    }

    @Test fun `days get night, morning, day and evening from the hours`() {
        val w = OpenMeteo.parseForecast(forecast, timeMs = 1)
        val dec3 = w.days.first { it.date == "2026-12-03" }
        assertEquals(listOf(-9.1, -6.2, -1.4, -5.0), dec3.parts.map { it!!.tempC })
        assertEquals(80, dec3.parts[3]!!.rainChance)
        // today has only some of the parts left
        val dec2 = w.days.first { it.date == "2026-12-02" }
        assertEquals(4, dec2.parts.size)
        assertEquals(-3.5, dec2.parts[2]!!.tempC, 0.001)
    }

    @Test fun `no precipitation lately means a dry glass`() {
        val dry = forecast.replace("[0.0,0.4,0.2,", "[0.0,0.0,0.0,")
        assertFalse(OpenMeteo.parseForecast(dry, timeMs = 1).now.wetLately)
    }

    @Test fun `the city search gives name, region, country and coordinates`() {
        val list = OpenMeteo.parseCities(
            """{"results":[{"name":"Бишкек","latitude":42.87,"longitude":74.59,"country":"Киргизия","admin1":"Бишкек"},
                          {"name":"Bishkek","latitude":1.0,"longitude":2.0}]}""",
        )
        assertEquals(City("Бишкек", "Киргизия", 42.87, 74.59), list[0])
        assertEquals("", list[1].country)
    }

    @Test fun `the forecast address asks for the current weather, hours and a week`() {
        val url = OpenMeteo.forecastUrl(City("X", "", 42.87, 74.59))
        assertTrue(url.startsWith("https://api.open-meteo.com/v1/forecast?latitude=42.87&longitude=74.59"))
        assertTrue("forecast_days=7" in url && "past_hours=3" in url && "timezone=auto" in url)
    }
}
