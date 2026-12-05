package app.smradio.playback.rec

import app.smradio.playback.rec.HlsBytes.adts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** How much AAC audio has passed, counted from the ADTS frame headers: HLS arrives in bursts, not in real time. */
class AdtsClockTest {
    private fun clockOf(bytes: ByteArray, piece: Int = bytes.size): AdtsClock {
        val c = AdtsClock()
        var i = 0
        while (i < bytes.size) { val n = minOf(piece, bytes.size - i); c.feed(bytes, i, n); i += n }
        return c
    }

    // 44.1 kHz: 1024 samples a frame
    private val tenSeconds = (1..431).fold(ByteArray(0)) { a, _ -> a + adts(200) }

    // 431 × 1024 / 44100 = 10.0078 s
    @Test fun `frames are counted into milliseconds`() = assertEquals(10_007L, clockOf(tenSeconds).ms)

    @Test fun `the count does not depend on how the bytes are cut`() =
        assertEquals(clockOf(tenSeconds).ms, clockOf(tenSeconds, piece = 3).ms)

    @Test fun `bytes per second follow the frames`() {
        val c = clockOf(tenSeconds)
        assertEquals(200.0 * 431 / (c.ms / 1000.0), c.bytesPerSec()!!, 0.5)
    }

    @Test fun `less than two seconds is too little to tell`() = assertNull(clockOf(adts(200) + adts(200)).bytesPerSec())

    @Test fun `garbage between frames is stepped over`() {
        val c = clockOf(adts(200) + byteArrayOf(1, 2, 3) + adts(200))
        assertEquals(2L, c.frames)
    }

    @Test fun `reset starts from zero`() {
        val c = clockOf(tenSeconds)
        c.reset()
        assertEquals(0L, c.ms)
    }
}
