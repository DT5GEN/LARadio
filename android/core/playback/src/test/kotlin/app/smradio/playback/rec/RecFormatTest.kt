package app.smradio.playback.rec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecFormatTest {
    @Test fun `the content type picks the file format`() {
        assertEquals(RecFormat.MP3, RecFormat.ofContentType("audio/mpeg"))
        assertEquals(RecFormat.MP3, RecFormat.ofContentType("Audio/MP3"))
        assertEquals(RecFormat.AAC, RecFormat.ofContentType("audio/aacp"))
        assertEquals(RecFormat.OGG, RecFormat.ofContentType("application/ogg"))
        assertNull(RecFormat.ofContentType("video/mp2t"))
        assertNull(RecFormat.ofContentType(""))
    }

    @Test fun `hls segments are aac or mp3`() {
        assertEquals(RecFormat.AAC, RecFormat.of(HlsSegmentDemux.Format.AAC))
        assertEquals(RecFormat.MP3, RecFormat.of(HlsSegmentDemux.Format.MP3))
        assertNull(RecFormat.of(null))
    }

    @Test fun `extension and mime go to the file`() {
        assertEquals("aac", RecFormat.AAC.ext)
        assertEquals("audio/mpeg", RecFormat.MP3.mime)
    }
}
