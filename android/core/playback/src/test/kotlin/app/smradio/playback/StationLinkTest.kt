package app.smradio.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The link of a shared station (D-228): everything in it was written by somebody else. */
class StationLinkTest {
    private val site = "https://dt5gen.github.io/LARadio/s/"
    private fun link(query: String) = StationLink.parse("$site?$query")

    @Test fun `there and back`() {
        for (name in listOf("KCRW 89.9", "Радио «Маяк»", "R&B = 100% + ?#", "Rock/Pop")) {
            val link = StationLink.of("rb-de-0123abcd", "de", name)!!
            assertEquals(link, StationLink.parse(link.url))
            assertEquals(link, StationLink.parse(link.url.replace(site, "smradio://station")))
        }
        assertEquals(site + "?id=kcrw&c=la&n=KCRW%2089.9", StationLink.of("kcrw", "la", "KCRW 89.9")!!.url)
    }

    @Test fun `the page with and without the last slash`() {
        assertEquals("kcrw", StationLink.parse("https://dt5gen.github.io/LARadio/s?id=kcrw&c=la&n=K")?.id)
        assertEquals("kcrw", StationLink.parse(site + "index.html?id=kcrw&c=la")?.id)
    }

    @Test fun `other addresses are not ours`() {
        for (a in listOf(
            null, "", "https://dt5gen.github.io/LARadio/stations.json?id=kcrw&c=la", "https://evil.example/LARadio/s/?id=kcrw&c=la",
            "https://dt5gen.github.io.evil.example/LARadio/s/?id=kcrw&c=la", "https://dt5gen.github.io@evil.example/LARadio/s/?id=kcrw&c=la",
            "http://dt5gen.github.io/LARadio/s/?id=kcrw&c=la", "smradio://other?id=kcrw&c=la", "smradio://stationx?id=kcrw&c=la", "file:///LARadio/s/?id=kcrw&c=la",
        )) {
            assertFalse("$a", StationLink.isLink(a))
            assertNull("$a", StationLink.parse(a))
        }
        assertTrue(StationLink.isLink("$site?id=../../x"))
    }

    @Test fun `a bad id or country is refused`() {
        for (id in listOf("", "../../etc", "a b", "KCRW", "x%00y", "-x", "a".repeat(81), "http%3A%2F%2Fx", "<b>", "u-de-1234", "к")) assertNull(id, link("id=$id&c=de&n=X"))
        for (c in listOf("", "d", "deu", "DE", "d1", "..", "%64%65%2F")) assertNull(c, link("id=kcrw&c=$c&n=X"))
        assertNull(link("c=la&n=X"))
        assertNull(link("id=kcrw&n=X"))
    }

    @Test fun `a long name is cut, and never in the middle of a sign`() {
        assertEquals(StationLink.NAME_MAX, link("id=kcrw&c=la&n=" + "a".repeat(5_000))!!.name.length)
        val faces = link("id=kcrw&c=la&n=" + "%F0%9F%93%BB".repeat(200))!!.name
        assertEquals(StationLink.NAME_MAX, faces.codePointCount(0, faces.length))
    }

    @Test fun `markup in the name stays letters, hidden signs go`() {
        assertEquals("<img src=x onerror=alert(1)>", link("id=kcrw&c=la&n=%3Cimg%20src=x%20onerror=alert(1)%3E")!!.name)
        assertEquals("AB C", link("id=kcrw&c=la&n=A%E2%80%AEB%0A%00%20%20C%E2%80%8B")!!.name)
        assertEquals("bad percents are no name", "", link("id=kcrw&c=la&n=%ZZ")!!.name)
        assertEquals("", link("id=kcrw&c=la")!!.name)
    }

    @Test fun `an address of a stream is not taken, nor anything else that was added`() {
        val plain = link("id=kcrw&c=la&n=K")
        assertEquals(plain, link("id=kcrw&c=la&n=K&url=http%3A%2F%2Fevil.example%2Fa.mp3&stream=http://evil.example/a.mp3&u=x#http://evil.example"))
        assertEquals("the first of two counts", plain, link("id=kcrw&c=la&n=K&id=evil&c=de&n=Z"))
        assertFalse(plain!!.url.contains("evil"))
    }

    @Test fun `a station of the listener's own has no link`() {
        assertNull(StationLink.of("u-de-1f2e3d", "de", "Mine"))
        assertTrue(StationLink.isOwn("u-de-1f2e3d"))
        assertFalse(StationLink.isOwn("kcrw"))
    }

    @Test fun `the beginning of the number in the station database`() {
        assertEquals("0123abcd", StationLink.of("rb-de-0123abcd", "de", "X")!!.uuidStart)
        assertNull("another country", StationLink.of("rb-fr-0123abcd", "de", "X")!!.uuidStart)
        assertNull("a name, not a number", StationLink.of("rb-de-bob-radio", "de", "X")!!.uuidStart)
        assertNull(StationLink.of("kcrw", "la", "X")!!.uuidStart)
    }
}
