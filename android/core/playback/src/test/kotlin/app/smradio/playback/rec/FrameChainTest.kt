package app.smradio.playback.rec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A recording may have every header in place and still lose frames: the sound of a frame begins in the frames before it. */
class FrameChainTest {
    /** 128 kbps, 48 kHz, stereo: 348 bytes for the sound. It begins [back] bytes before the frame and takes [size] bytes. */
    private fun frame(back: Int, size: Int): ByteArray = MpegBytes.frame128().also {
        val bits = StringBuilder(back.toString(2).padStart(9, '0')).append("0".repeat(3 + 8))
        bits.append((size * 8).toString(2).padStart(12, '0')).append("0".repeat(47))
        bits.toString().padEnd(32 * 8, '0').chunked(8).forEachIndexed { i, b -> it[4 + i] = b.toInt(2).toByte() }
    }

    /** every frame leaves 100 bytes unused, the next ones take them back: a chain as an encoder makes it */
    private fun song(count: Int): List<ByteArray> = List(count) { if (it == 0) frame(0, 248) else frame(100, 348) }

    private fun join(l: List<ByteArray>) = l.fold(ByteArray(0)) { a, b -> a + b }
    private fun check(b: ByteArray, ext: String = "mp3") = FrameChain.check(ext, b.inputStream())

    @Test fun `a whole song has nothing lost`() {
        val r = check(join(song(100)))
        assertEquals(100, r.frames)
        assertEquals(2_400L, r.ms)
        assertEquals(0, r.lost)
        assertTrue(r.whole)
    }

    @Test fun `the first frames of a song cut out of the air are not a loss`() {
        assertEquals(0, check(join(song(100).drop(1))).lost)
    }

    @Test fun `a frame missing in the middle leaves the next one without its sound`() {
        val r = check(join(song(100).filterIndexed { i, _ -> i != 50 }.toMutableList().also { it[50] = frame(200, 348) }))
        assertEquals(99, r.frames)
        assertEquals(1, r.lost)
        assertEquals(1_200L, r.firstMs)
        assertFalse(r.whole)
    }

    @Test fun `extra bytes between frames are counted and the frame after them is lost`() {
        val s = song(100)
        val r = check(join(s.take(40)) + ByteArray(3) + join(s.drop(40)))
        assertEquals(100, r.frames)
        assertEquals(3L, r.junk)
        assertEquals(1, r.lost)
    }

    @Test fun `bytes missing inside a frame lose that place`() {
        val s = join(song(100))
        val at = 384 * 60 + 200
        val r = check(s.copyOfRange(0, at) + s.copyOfRange(at + 10, s.size))
        assertFalse(r.whole)
        assertEquals(1_440L, r.firstMs)
    }

    @Test fun `the tag in front and the half frame at the end are not a loss`() {
        val tag = "ID3".toByteArray() + byteArrayOf(3, 0, 0, 0, 0, 0, 20) + ByteArray(20)
        val r = check(tag + join(song(50)) + frame(100, 348).copyOf(120))
        assertEquals(50, r.frames)
        assertTrue(r.whole)
    }

    @Test fun `a file longer than the reading buffer is read to the end`() = assertEquals(2_000, check(join(song(2_000))).frames)

    @Test fun `low sample rates have a shorter side block`() {
        val r = check(MpegBytes.frames(50, MpegBytes.frame64Low()))
        assertEquals(50, r.frames)
        assertTrue(r.whole)
    }

    @Test fun `aac frames depend on nothing, only extra bytes show`() {
        val f = ByteArray(200).also {
            it[0] = 0xFF.toByte(); it[1] = 0xF1.toByte(); it[2] = 0x50; it[3] = 0x80.toByte(); it[4] = (200 shr 3).toByte(); it[6] = 0xFC.toByte()
        }
        assertTrue(check(MpegBytes.frames(30, f), "aac").whole)
        val r = check(MpegBytes.frames(30, f) + ByteArray(5) + MpegBytes.frames(30, f), "aac")
        assertEquals(60, r.frames)
        assertEquals(1, r.lost)
    }

    @Test fun `other files are not checked`() {
        assertEquals(0, check(ByteArray(5_000), "ogg").frames)
        assertEquals(0, check(ByteArray(5_000)).frames)
    }
}
