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

    @Test fun `a long broadcast is not kept, nor a song without room`() {
        assertTrue(WholeSong.fits(300_000, 44_100, 512_000_000))
        assertFalse(WholeSong.fits(300_000, 44_100, 64_000_000))
        assertFalse(WholeSong.fits(3_600_000, 44_100, 4_000_000_000))
    }
}
