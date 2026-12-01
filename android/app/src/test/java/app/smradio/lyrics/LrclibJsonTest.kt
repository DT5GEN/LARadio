package app.smradio.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Answers of the LRCLIB API (lrclib.net/docs). */
class LrclibJsonTest {
    private val record = """{"id":1,"trackName":"Umbrella","artistName":"Rihanna","duration":275.0,"instrumental":false,
        "plainLyrics":"You have my heart","syncedLyrics":"[00:20.00]You have my heart\n[00:24.50]And we'll never be worlds apart"}"""

    @Test fun `a record with synced lyrics`() {
        val l = LrclibJson.record(record)!!
        assertEquals(2, l.lines.size)
        assertEquals(LrcLine(24_500, "And we'll never be worlds apart"), l.lines[1])
        assertEquals("You have my heart", l.plain)
    }

    @Test fun `an instrumental record has no text`() {
        val l = LrclibJson.record("""{"id":2,"instrumental":true,"plainLyrics":null,"syncedLyrics":null}""")!!
        assertTrue(l.instrumental)
        assertTrue(l.lines.isEmpty())
    }

    @Test fun `search prefers a result with synced lyrics`() {
        val body = """[{"id":3,"instrumental":false,"plainLyrics":"plain only","syncedLyrics":null},$record]"""
        assertEquals(2, LrclibJson.search(body)!!.lines.size)
    }

    @Test fun `search falls back to plain lyrics`() =
        assertEquals("plain only", LrclibJson.search("""[{"id":3,"instrumental":false,"plainLyrics":"plain only","syncedLyrics":null}]""")!!.plain)

    @Test fun `an empty search finds nothing`() = assertNull(LrclibJson.search("[]"))

    @Test fun `garbage is not lyrics`() {
        assertNull(LrclibJson.record("not json"))
        assertNull(LrclibJson.search("{\"code\":404}"))
    }
}
