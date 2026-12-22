package app.smradio.playback

import app.smradio.playback.DecoderFallback.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The decoder of the phone loses frames: the one of Android takes over; when that loses them too, the file is to blame. */
class DecoderFallbackTest {
    private val f = DecoderFallback()
    private val sec = "c2.sec.mp3.decoder"
    private val android = "c2.android.mp3.decoder"

    @Test fun `the decoder of the phone is replaced after a series`() {
        assertFalse(f.plain("audio/mpeg"))
        assertEquals(Step.REPLACE, f.onSeries("rec:1", "audio/mpeg", sec))
        assertTrue(f.plain("audio/mpeg"))
        assertFalse(f.plain("audio/mp4a-latm"))
    }

    @Test fun `it stays replaced for the next songs`() {
        f.onSeries("rec:1", "audio/mpeg", sec)
        assertTrue(f.plain("audio/mpeg"))
        assertEquals(Step.NOTHING, f.onSeries("rec:1", "audio/mpeg", sec))
    }

    @Test fun `when the other one loses frames too the phone gets its decoder back`() {
        f.onSeries("rec:1", "audio/mpeg", sec)
        assertEquals(Step.FILE, f.onSeries("rec:1", "audio/mpeg", android))
        assertFalse(f.plain("audio/mpeg"))
        assertEquals(Step.NOTHING, f.onSeries("rec:1", "audio/mpeg", sec))
        assertEquals(Step.REPLACE, f.onSeries("rec:2", "audio/mpeg", sec))
    }

    @Test fun `a song that Android decodes badly from the start is the file`() {
        assertEquals(Step.FILE, f.onSeries("rec:1", "audio/mp4a-latm", android))
        assertEquals(Step.NOTHING, f.onSeries("rec:1", "audio/mp4a-latm", android))
    }

    @Test fun `the decoders of Android go first only when asked`() {
        val list = listOf(sec, android)
        assertEquals(list, f.order("audio/mpeg", list) { it })
        f.onSeries("rec:1", "audio/mpeg", sec)
        assertEquals(listOf(android, sec), f.order("audio/mpeg", list) { it })
        assertEquals(listOf("OMX.google.mp3.decoder", "OMX.SEC.mp3.dec"), f.order("audio/mpeg", listOf("OMX.SEC.mp3.dec", "OMX.google.mp3.decoder")) { it })
    }
}
