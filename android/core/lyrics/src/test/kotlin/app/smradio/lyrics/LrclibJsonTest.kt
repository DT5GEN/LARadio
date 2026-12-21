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

    @Test fun `with a known length the nearest version is taken, not the first`() {
        fun version(id: Int, sec: Int, words: String) = """{"id":$id,"duration":$sec,"instrumental":false,"plainLyrics":"$words","syncedLyrics":"[00:20.00]$words"}"""
        val body = "[${version(1, 301, "live")},${version(2, 237, "edit")},${version(3, 263, "album")}]"
        assertEquals("edit", LrclibJson.search(body, 235)!!.plain)
        assertEquals("album", LrclibJson.search(body, 270)!!.plain)
        assertEquals("live", LrclibJson.search(body)!!.plain)
    }

    @Test fun `an empty search finds nothing`() = assertNull(LrclibJson.search("[]"))

    @Test fun `garbage is not lyrics`() {
        assertNull(LrclibJson.record("not json"))
        assertNull(LrclibJson.search("{\"code\":404}"))
    }

    @Test fun `search results keep artist, title, length and their lyrics`() {
        val hits = LrclibJson.hits("""[$record,{"id":9,"trackName":"Live Your Life","artistName":"T.I.","albumName":"Paper Trail","duration":338,"instrumental":false,"plainLyrics":"My life","syncedLyrics":null}]""")
        assertEquals(2, hits.size)
        assertEquals(Song("Rihanna", "Umbrella", 275), hits[0].song)
        assertEquals(2, hits[0].lyrics.lines.size)
        assertEquals("Paper Trail", hits[1].album)
        assertEquals("My life", hits[1].lyrics.plain)
    }

    @Test fun `results without any text are left out`() =
        assertTrue(LrclibJson.hits("""[{"id":2,"trackName":"Intro","artistName":"X","instrumental":true,"plainLyrics":null,"syncedLyrics":null}]""").isEmpty())

    @Test fun `a broken answer gives no results`() = assertTrue(LrclibJson.hits("oops").isEmpty())

    @Test fun `the record tells the song length`() = assertEquals(275, LrclibJson.record(record)!!.durationSec)

    @Test fun `a record without an id is not lyrics`() = assertNull(LrclibJson.record("""{"plainLyrics":"x"}"""))

    @Test fun `the search takes synced lyrics first, otherwise plain text`() {
        val plain = """{"id":3,"plainLyrics":"plain only","syncedLyrics":null}"""
        assertEquals("You have my heart", LrclibJson.search("""[$plain,$record]""")!!.plain)
        assertNull(LrclibJson.search("""[{"id":4,"instrumental":true}, 5, "x"]"""))
    }

    @Test fun `a hit may name its title as name and may have no length or album`() {
        val hit = LrclibJson.hits("""[{"id":5,"name":"Nokia","artistName":"Drake","duration":0,"albumName":" ","plainLyrics":"Pick up"}]""").single()
        assertEquals(Song("Drake", "Nokia"), hit.song)
        assertNull(hit.album)
    }

    @Test fun `hits without artist or title, or not objects at all, are left out`() = assertTrue(
        LrclibJson.hits("""[{"id":6,"trackName":"Song","plainLyrics":"x"},{"id":7,"artistName":"X","trackName":" ","plainLyrics":"x"},1,{"artistName":"Y","trackName":"Z","plainLyrics":"x"}]""").isEmpty(),
    )

    @Test fun `a length or flag of the wrong type is ignored`() {
        val l = LrclibJson.record("""{"id":8,"duration":"long","instrumental":"yes","plainLyrics":"x","syncedLyrics":5}""")!!
        assertNull(l.durationSec)
        assertEquals(false, l.instrumental)
        assertTrue(l.lines.isEmpty())
    }
}
