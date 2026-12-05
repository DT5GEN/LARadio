package app.smradio.playback.rec

import app.smradio.playback.rec.HlsRoute.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a connection the player opens carries: an HLS playlist, an HLS segment or an ordinary live stream. */
class HlsRouteTest {
    private val manifest = "https://stream.revma.ihrhls.com/zc185/hls.m3u8"

    @Test fun `a playlist is told by its address`() = assertEquals(Kind.MANIFEST, HlsRoute.of("", manifest, hls = false, icy = false))

    @Test fun `a playlist is told by its content type`() =
        assertEquals(Kind.MANIFEST, HlsRoute.of("application/vnd.apple.mpegurl", "https://x/live?token=1", hls = false, icy = false))

    @Test fun `a playlist address with a query is still a playlist`() =
        assertEquals(Kind.MANIFEST, HlsRoute.of("", "$manifest?aw_0_1st.playerid=x", hls = true, icy = false))

    @Test fun `after a playlist the other files are segments`() =
        assertEquals(Kind.SEGMENT, HlsRoute.of("audio/aac", "https://x/zc185/seg_123.aac", hls = true, icy = false))

    @Test fun `without a playlist first an aac file is a live stream`() =
        assertEquals(Kind.STREAM, HlsRoute.of("audio/aac", "https://x/stream.aac", hls = false, icy = false))

    // a station falls back from HLS to its Icecast stream: ICY headers mean a live stream again
    @Test fun `icy headers mean a live stream even after a playlist`() =
        assertEquals(Kind.STREAM, HlsRoute.of("audio/mpeg", "https://x/live.mp3", hls = true, icy = true))

    @Test fun `a segment is taken once`() {
        val seen = SeenSegments(3)
        assertTrue(seen.add("https://x/1.aac"))
        assertFalse(seen.add("https://x/1.aac"))
    }

    @Test fun `old segments are forgotten past the capacity`() {
        val seen = SeenSegments(2)
        seen.add("a"); seen.add("b"); seen.add("c")
        assertTrue(seen.add("a"))
    }

    @Test fun `clear forgets everything`() {
        val seen = SeenSegments(2)
        seen.add("a")
        seen.clear()
        assertTrue(seen.add("a"))
    }
}
