package app.smradio.playback.rec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The two kinds of HLS playlist: the list of qualities and the list of segments. */
class HlsPlaylistTest {
    private val base = "https://radiohub.kz/s/retrofm/112/playlist.m3u8?hlssid=abc"

    private val master = """
        #EXTM3U
        #EXT-X-STREAM-INF:BANDWIDTH=64000,CODECS="mp4a.40.5"
        low/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=128000,CODECS="mp4a.40.2"
        https://cdn.example.com/high/index.m3u8?t=1
    """.trimIndent()

    private val media = """
        #EXTM3U
        #EXT-X-VERSION:3
        #EXT-X-TARGETDURATION:6
        #EXT-X-MEDIA-SEQUENCE:2041
        #EXTINF:6.000,
        l0_a.ts
        #EXTINF:6.000,title="x"
        l0_b.ts
        #EXTINF:5.5,
        /abs/l0_c.ts
    """.trimIndent()

    @Test fun `a master playlist lists its qualities by bandwidth`() {
        val p = HlsPlaylist.parse(master, base) as HlsPlaylist.Master
        assertEquals(listOf(64000, 128000), p.variants.map { it.bandwidth })
        assertEquals("https://radiohub.kz/s/retrofm/112/low/index.m3u8", p.variants[0].url)
        assertEquals("https://cdn.example.com/high/index.m3u8?t=1", p.variants[1].url)
    }

    @Test fun `the best quality is the highest bandwidth`() {
        val p = HlsPlaylist.parse(master, base) as HlsPlaylist.Master
        assertEquals("https://cdn.example.com/high/index.m3u8?t=1", p.best()?.url)
    }

    @Test fun `a media playlist numbers its segments from the media sequence`() {
        val p = HlsPlaylist.parse(media, base) as HlsPlaylist.Media
        assertEquals(listOf(2041L, 2042L, 2043L), p.segments.map { it.sequence })
        assertEquals(6, p.targetDurationSec)
    }

    @Test fun `segment addresses are resolved against the playlist`() {
        val p = HlsPlaylist.parse(media, base) as HlsPlaylist.Media
        assertEquals("https://radiohub.kz/s/retrofm/112/l0_a.ts", p.segments[0].url)
        assertEquals("https://radiohub.kz/abs/l0_c.ts", p.segments[2].url)
    }

    @Test fun `a live playlist has no end`() {
        val p = HlsPlaylist.parse(media, base) as HlsPlaylist.Media
        assertTrue(!p.ended)
        assertTrue((HlsPlaylist.parse("$media\n#EXT-X-ENDLIST", base) as HlsPlaylist.Media).ended)
    }

    @Test fun `windows line ends are fine`() {
        val p = HlsPlaylist.parse(media.replace("\n", "\r\n"), base) as HlsPlaylist.Media
        assertEquals(3, p.segments.size)
    }

    @Test fun `text that is not a playlist gives nothing`() =
        assertEquals(null, HlsPlaylist.parse("<html>404</html>", base))
}
