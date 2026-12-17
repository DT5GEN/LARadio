package app.smradio.playback.rec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The bitrate of an MP3 stream from its frame headers: it does not depend on how fast the network brings it (D-162). */
class MpegClockTest {
    private fun clockOf(bytes: ByteArray, piece: Int = bytes.size): MpegClock {
        val c = MpegClock()
        var i = 0
        while (i < bytes.size) { val n = minOf(piece, bytes.size - i); c.feed(bytes, i, n); i += n }
        return c
    }

    private val tenSeconds = MpegBytes.frames(417, MpegBytes.frame128())

    @Test fun `128 kbps is 16000 bytes a second`() = assertEquals(16_000.0, clockOf(tenSeconds).bytesPerSec()!!, 0.1)

    @Test fun `the count does not depend on how the bytes are cut`() =
        assertEquals(clockOf(tenSeconds).ms, clockOf(tenSeconds, piece = 3).ms)

    @Test fun `a low sample rate frame holds half the samples`() =
        assertEquals(8_000.0, clockOf(MpegBytes.frames(417, MpegBytes.frame64Low())).bytesPerSec()!!, 0.1)

    @Test fun `less than two seconds is too little to tell`() =
        assertNull(clockOf(MpegBytes.frames(50, MpegBytes.frame128())).bytesPerSec())

    @Test fun `a connection that starts inside a frame still gives the bitrate`() {
        val c = clockOf(tenSeconds.copyOfRange(100, tenSeconds.size))
        assertEquals(16_000.0, c.bytesPerSec()!!, 0.1)
    }

    @Test fun `a header that is not followed by another frame does not count`() {
        // looks like a 320 kbps header, but there is no frame where this one would end
        val fake = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0xE4.toByte(), 0)
        val c = clockOf(fake + ByteArray(1_500) + tenSeconds)
        assertEquals(16_000.0, c.bytesPerSec()!!, 0.1)
    }

    @Test fun `reset starts from zero`() {
        val c = clockOf(tenSeconds)
        c.reset()
        assertEquals(0L, c.ms)
        assertNull(c.bytesPerSec())
    }
}
