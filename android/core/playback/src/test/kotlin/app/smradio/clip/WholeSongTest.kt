package app.smradio.clip

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WholeSongTest {
    /** a thousand frames a second, every sample is its own number */
    private fun song() = WholeSong(1000, 5_000)
    private fun WholeSong.second(n: Int, channels: Int = 1) = put(ShortArray(1000 * channels) { (n * 1000 + it / channels).toShort() }, 1000 * channels, channels, n * 1_000_000L)

    @Test fun `a piece is there as soon as it has been read`() {
        val song = song()
        song.second(0); song.second(1)
        assertNull("not read so far", song.piece(ClipRange(1_500, 1_000)))
        song.second(2, channels = 2)
        val piece = song.piece(ClipRange(1_500, 1_000))!!
        assertEquals(1_000, piece.frames)
        assertArrayEquals(shortArrayOf(1500, 1500, 1501, 1501), piece.samples.copyOf(4))
        assertEquals(2499, piece.samples.last().toInt())
    }

    @Test fun `it is listened to while the rest is still read`() {
        val song = song()
        song.second(0)
        assertNull("not even the beginning", song.begun(ClipRange(800, 3_000)))
        val piece = song.begun(ClipRange(500, 3_000))!!
        song.second(1); song.second(2)
        val late = ShortArray(2)
        piece.read(2_000, late, 1)
        assertEquals("it has come meanwhile", 2_500, late[0].toInt())
    }

    @Test fun `the end of the song may come earlier than it was said`() {
        val song = song()
        repeat(4) { song.second(it) }
        assertNull(song.piece(ClipRange(3_000, 2_000)))
        song.over()
        assertEquals(1_000, song.piece(ClipRange(3_000, 2_000))!!.frames)
        assertNull(song.piece(ClipRange(4_500, 500)))
    }

    @Test fun `what is over the length is left out`() {
        val song = song()
        repeat(9) { song.second(it) }
        assertNotNull(song.piece(ClipRange(4_000, 1_000)))
    }

    @Test fun `a long broadcast is not kept`() {
        assertTrue(WholeSong.fits(600_000))
        assertFalse(WholeSong.fits(3_600_000))
    }

    @Test fun `packets go one after another though their times are rounded, a real gap stays`() {
        val rate = 44_100
        val laid = LaidSound(rate, rate * 2, 0)
        for (n in 0 until 20) laid.put(ShortArray(1024) { (n * 1024 + it + 1).toShort() }, 1024, 1, n * 1024L * 1_000_000 / rate)
        val got = laid.pcm.part(0, rate).samples
        for (f in 0 until 20 * 1024) assertEquals((f + 1).toShort(), got[f * 2])
        laid.put(ShortArray(10) { 7 }, 10, 1, 1_500_000)
        assertEquals(7, laid.pcm.samples[rate * 3 / 2 * 2].toInt())
        assertEquals(0, laid.pcm.samples[rate * 2].toInt())
    }
}
