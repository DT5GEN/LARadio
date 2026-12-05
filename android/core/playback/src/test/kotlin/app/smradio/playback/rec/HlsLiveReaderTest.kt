package app.smradio.playback.rec

import app.smradio.playback.rec.HlsBytes.adts
import app.smradio.playback.rec.HlsBytes.tag
import app.smradio.playback.rec.HlsBytes.textFrame
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Recording an HLS station on its own (scheduled recording): playlist after playlist, each new segment once. */
class HlsLiveReaderTest {
    private val master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=128000\nmedia.m3u8\n"

    private fun media(first: Long, count: Int, end: Boolean = false) = buildString {
        append("#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXT-X-MEDIA-SEQUENCE:$first\n")
        for (s in first until first + count) append("#EXTINF:6.0,\nseg$s.aac\n")
        if (end) append("#EXT-X-ENDLIST\n")
    }

    private fun segment(s: Long) = tag(textFrame("TIT2", "Song $s")) + adts(100, fill = s.toInt())

    private class Run(val audio: ByteArrayOutputStream = ByteArrayOutputStream(), val fetched: MutableList<String> = mutableListOf(), var sleeps: Int = 0)

    /** [playlists]: what media.m3u8 answers on each load. */
    private fun run(playlists: List<String>): Run {
        val r = Run()
        var loads = 0
        val reader = HlsLiveReader(
            fetch = { url ->
                r.fetched += url.substringAfterLast('/')
                when {
                    url.endsWith("live.m3u8") -> master.toByteArray()
                    url.endsWith("media.m3u8") -> playlists[minOf(loads++, playlists.size - 1)].toByteArray()
                    else -> segment(url.substringAfterLast("seg").substringBefore(".aac").toLong())
                }
            },
            sleep = { r.sleeps++ },
        )
        reader.run("https://x/live.m3u8", keepGoing = { loads < 20 }) { f, b, off, n ->
            assertEquals(HlsSegmentDemux.Format.AAC, f)
            r.audio.write(b, off, n)
        }
        return r
    }

    @Test fun `the reader starts near the live edge`() {
        val r = run(listOf(media(100, 6, end = true)))
        assertEquals(listOf("live.m3u8", "media.m3u8", "seg103.aac", "seg104.aac", "seg105.aac"), r.fetched)
    }

    @Test fun `each segment is taken once across playlist reloads`() {
        val r = run(listOf(media(100, 3), media(101, 3), media(102, 3, end = true)))
        val segs = r.fetched.filter { it.startsWith("seg") }
        assertEquals(listOf("seg100.aac", "seg101.aac", "seg102.aac", "seg103.aac", "seg104.aac"), segs)
    }

    @Test fun `the audio of the segments comes out without the tags`() {
        val r = run(listOf(media(1, 2, end = true)))
        assertArrayEquals(adts(100, fill = 1) + adts(100, fill = 2), r.audio.toByteArray())
    }

    @Test fun `with nothing new the reader waits before the next load`() {
        val r = run(listOf(media(100, 3), media(100, 3), media(101, 3, end = true)))
        assertEquals(true, r.sleeps >= 1)
    }

    @Test fun `stopping ends the reading`() {
        val r = Run()
        HlsLiveReader(fetch = { r.fetched += it; media(1, 3).toByteArray() }, sleep = {})
            .run("https://x/media.m3u8", keepGoing = { false }) { _, _, _, _ -> }
        assertEquals(0, r.fetched.size)
    }

    @Test(expected = IOException::class)
    fun `a page that is not a playlist is an error`() {
        HlsLiveReader(fetch = { "<html>".toByteArray() }, sleep = {}).run("https://x/live.m3u8", keepGoing = { true }) { _, _, _, _ -> }
    }
}
