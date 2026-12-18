package app.smradio.playback.rec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** One clock for what the recorder receives: the frames of the format that is playing. */
class StreamClockTest {
    @Test fun `mp3 frames are counted`() {
        val c = StreamClock()
        val b = MpegBytes.frames(417, MpegBytes.frame128())
        c.feed(RecFormat.MP3, b, 0, b.size)
        assertEquals(16_000.0, c.bytesPerSec()!!, 0.1)
    }

    @Test fun `aac frames are counted`() {
        val c = StreamClock()
        repeat(431) { HlsBytes.adts(200).let { f -> c.feed(RecFormat.AAC, f, 0, f.size) } }
        assertEquals(200 * 44_100 / 1024.0, c.bytesPerSec()!!, 5.0)
    }

    @Test fun `ogg pages say nothing here`() {
        val c = StreamClock()
        c.feed(RecFormat.OGG, ByteArray(100_000), 0, 100_000)
        assertNull(c.bytesPerSec())
    }

    @Test fun `reset forgets the previous stream`() {
        val c = StreamClock()
        val b = MpegBytes.frames(417, MpegBytes.frame128())
        c.feed(RecFormat.MP3, b, 0, b.size)
        c.reset()
        assertNull(c.bytesPerSec())
    }
}
