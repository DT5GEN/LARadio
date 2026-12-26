package app.smradio.skins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder

/** Short videos for an open polaroid: which copy of a Commons file is played, and which places have one. */
class CommonsVideosTest {
    private val waves = VideoClip("Waves_at_Venice.webm", "Прибой", setOf("Venice Beach"), 10, 25)
    private val canals = VideoClip("Waves_at_Venice.webm", "Каналы", setOf("Venice Canals"), 40, 55)
    private val surf = VideoClip("Surf.ogg", "Волны", setOf("Malibu Beaches"), 0, 15)
    private val clips = listOf(waves, canals, surf)

    private fun copy(height: Int, type: String = "video/webm; codecs=\\\"vp9, opus\\\"") =
        """{"src":"https://u/$height","type":"$type","height":$height}"""

    private fun page(title: String, vararg copies: String, license: String = "CC BY 3.0") =
        """{"title":"File:$title","videoinfo":[{"descriptionurl":"https://c/$title","derivatives":[${copies.joinToString(",")}],
            "extmetadata":{"Artist":{"value":"<a href='x'>Ann</a>"},"LicenseShortName":{"value":"$license"},"DateTime":{"value":1.5}}}]}"""

    private fun answer(vararg pages: String) = """{"query":{"pages":[${pages.joinToString(",")}]}}"""

    private fun parse(vararg pages: String) = CommonsVideos.parse(answer(*pages), clips)

    @Test fun `one request asks for every file once, with its smaller copies`() {
        val url = URLDecoder.decode(CommonsVideos.requestUrl(clips), "UTF-8")
        assertTrue(url, "titles=File:Waves_at_Venice.webm|File:Surf.ogg" in url)
        assertTrue(url, "prop=videoinfo" in url && "derivatives" in url && "Artist|LicenseShortName" in url)
    }

    @Test fun `the biggest copy up to 480 lines is played`() {
        val found = parse(page("Waves at Venice.webm", copy(240), copy(480), copy(1080)))!!
        assertEquals(listOf("https://u/480", "https://u/480"), found.map { it.url })
        assertEquals(listOf(waves, canals), found.map { it.clip })
        assertEquals("Ann", found[0].author)
        assertEquals("https://c/Waves at Venice.webm", found[0].pageUrl)
    }

    @Test fun `copies the phone may not play are passed over`() {
        val quicktime = copy(360, "video/quicktime; codecs=\\\"mp4v\\\"")
        val theora = copy(480, "video/ogg; codecs=\\\"theora, vorbis\\\"")
        assertEquals("https://u/240", parse(page("Surf.ogg", quicktime, theora, copy(240)))!!.single().url)
        assertEquals(emptyList<HeaderVideo>(), parse(page("Surf.ogg", quicktime, theora, copy(1080))))
    }

    @Test fun `a file that is gone or not free is left out`() {
        assertEquals(emptyList<HeaderVideo>(), parse("""{"title":"File:Surf.ogg","missing":true}"""))
        assertEquals(emptyList<HeaderVideo>(), parse(page("Surf.ogg", copy(480), license = "CC BY-NC 2.0")))
        assertNull(CommonsVideos.parse("<html>sign in</html>", clips))
    }

    @Test fun `the author of a file cut into several clips is named once`() {
        val credits = CommonsVideos.credits(parse(page("Waves at Venice.webm", copy(480)), page("Surf.ogg", copy(480)))!!)
        assertEquals(listOf("▶ Прибой — Ann, CC BY 3.0", "▶ Волны — Ann, CC BY 3.0"), credits.map(PhotoCredits::line))
        assertEquals(2, credits.map { it.title }.distinct().size)
    }

    // ---- the clip for an open photo

    private val both = parse(page("Waves at Venice.webm", copy(480)), page("Surf.ogg", copy(480)))!!

    @Test fun `a place without a video has none`() {
        assertNull(CommonsVideos.pick(both, "Echo Park", last = null, random = java.util.Random(1)))
        assertEquals(surf, CommonsVideos.pick(both, "Malibu Beaches", last = surf, random = java.util.Random(1))?.clip)
    }

    @Test fun `a place with several videos does not repeat the last one`() {
        val more = both + both[0].copy(clip = canals.copy(places = setOf("Venice Beach")))
        repeat(20) {
            assertEquals("Каналы", CommonsVideos.pick(more, "Venice Beach", last = waves, random = java.util.Random(it.toLong()))?.clip?.caption)
        }
    }

    // ---- the list itself

    private val captions = LaPlaces.all.map { it.caption } + LaPhotos.picks.map { it.caption }

    @Test fun `every clip belongs to a place of the header and is short`() {
        for (c in LaVideos.clips) {
            assertTrue("$c", c.places.isNotEmpty() && captions.containsAll(c.places))
            assertTrue("$c", c.startSec >= 0 && c.endSec - c.startSec in 6..20)
        }
        assertEquals(LaVideos.clips.size, LaVideos.clips.distinct().size)
        assertTrue(LaVideos.has("Venice Beach"))
        assertTrue(!LaVideos.has("Downtown from the Hills"))
    }
}
