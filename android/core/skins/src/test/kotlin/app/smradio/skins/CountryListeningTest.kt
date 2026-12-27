package app.smradio.skins

import org.junit.Assert.assertEquals
import org.junit.Test

/** The photos follow the country whose stations sound for five minutes (D-227). */
class CountryListeningTest {
    private val listening = CountryListening()
    private var now = 1_000L

    /** [seconds] of [country] (null: silence), a look every second; what came out of it */
    private fun hear(country: String?, seconds: Int): List<String> = (1..seconds).mapNotNull {
        now += 1_000
        listening.tick(now, country)
    }

    @Test fun `five minutes of a country bring its photos, once`() {
        assertEquals(emptyList<String>(), hear("de", 300))
        assertEquals(listOf("de"), hear("de", 600))
    }

    @Test fun `another country starts the count anew`() {
        hear("de", 280)
        assertEquals(emptyList<String>(), hear("fr", 280))
        assertEquals("the minutes before do not count", emptyList<String>(), hear("de", 280))
        assertEquals(listOf("de"), hear("de", 30))
    }

    @Test fun `a short pause stops the count and does not lose it`() {
        hear("de", 200)
        hear(null, 120)
        assertEquals("the pause is not listening", emptyList<String>(), hear("de", 90))
        assertEquals(listOf("de"), hear("de", 20))
    }

    @Test fun `after a long silence it starts anew`() {
        hear("de", 280)
        hear(null, 601)
        assertEquals(emptyList<String>(), hear("de", 280))
    }

    @Test fun `recordings do not count, they are silence for the radio`() = assertEquals(emptyList<String>(), hear(null, 1_000))

    @Test fun `back to the first country after another one`() {
        assertEquals(listOf("de"), hear("de", 310))
        assertEquals(listOf("fr"), hear("fr", 310))
        assertEquals(listOf("de"), hear("de", 310))
    }

    @Test fun `rare looks count the same time`() {
        val out = (1..40).mapNotNull { now += 10_000; listening.tick(now, "se") }
        assertEquals(listOf("se"), out)
    }
}
