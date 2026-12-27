package app.smradio.skins

import org.junit.Assert.assertEquals
import org.junit.Test

/** The photos of the header follow the country listened to (D-227). */
class HeaderCountryTest {
    private class Memory(override var heardCountry: String = "la", override var photosFollow: Boolean = true) : HeaderCountryStore

    private val store = Memory()
    private var now = 0L
    private fun header(s: Memory = store) = HeaderCountry(s) { it != "cu" }
    private val header = header()
    private val tabs = listOf("la", "de", "cu")

    private fun hear(country: String?, minutes: Int) = repeat(minutes * 60) { now += 1_000; header.tick(now, country, tabs) }

    @Test fun `until something is heard the photos are of Los Angeles`() {
        assertEquals("la", header.current.value)
        hear(null, 60)
        assertEquals("la", header.current.value)
    }

    @Test fun `a chosen country brings its photos after five minutes, and they stay after a restart`() {
        hear("de", 5)
        assertEquals("la", header.current.value)
        hear("de", 1)
        assertEquals("de", header.current.value)
        hear(null, 60)
        assertEquals("de", header.current.value)
        assertEquals("de", header(store).current.value)
        hear("la", 6)
        assertEquals("la", header.current.value)
    }

    @Test fun `a country that is not chosen changes nothing`() {
        hear("fr", 20)
        assertEquals("la", header.current.value)
    }

    @Test fun `a country without photos leaves those shown`() {
        hear("de", 6)
        hear("cu", 20)
        assertEquals("de", header.current.value)
    }

    @Test fun `the settings hold it at Los Angeles, and let it follow again`() {
        hear("de", 6)
        header.follow = false
        assertEquals("la", header.current.value)
        assertEquals(false, store.photosFollow)
        header.follow = true
        assertEquals("de", header.current.value)
    }
}
