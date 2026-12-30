package app.smradio.clip

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmTest {
    @Test fun `soft edges in its place, also when the end came early`() {
        val pcm = Pcm(1000, ShortArray(2000) { 1000 })
        pcm.fadeIn(100); pcm.fadeOut(800, 100)
        assertEquals(0, pcm.samples[0].toInt())
        assertEquals(500, pcm.samples[50 * 2].toInt())
        assertEquals(1000, pcm.samples[400 * 2].toInt())
        assertEquals(500, pcm.samples[749 * 2].toInt())
        assertEquals(0, pcm.samples[799 * 2 + 1].toInt())
        pcm.fadeOut(5, 100)
    }

    private fun flat(frames: Int, value: Int, rate: Int = 1_000) = Pcm(rate, ShortArray(frames * 2) { value.toShort() })

    @Test fun `comes in and goes out softly`() {
        val p = flat(2_000, 10_000).faded(300)
        assertEquals(0, p.samples.first().toInt())
        assertEquals(0, p.samples.last().toInt())
        assertEquals(5_000, p.samples[150 * 2].toInt())
        assertEquals("the middle is left alone", 10_000, p.samples[1_000 * 2].toInt())
        assertEquals(2_000, p.ms)
    }

    @Test fun `a piece shorter than its edges has no hole`() {
        assertTrue(flat(100, 10_000).faded(300).peak() > 0.25f)
        assertEquals(0, flat(0, 1).faded().frames)
    }

    @Test fun `as long as it is asked for`() {
        val p = Pcm(1_000, shortArrayOf(1, 1, 2, 2, 3, 3))
        assertArrayEquals(shortArrayOf(1, 1, 2, 2, 3, 3, 1, 1), p.fitted(4, around = true).samples)
        assertArrayEquals(shortArrayOf(1, 1, 2, 2, 3, 3, 0, 0), p.fitted(4, around = false).samples)
        assertArrayEquals(shortArrayOf(1, 1), p.fitted(1, around = true).samples)
        assertArrayEquals(shortArrayOf(0, 0), Pcm(1_000, ShortArray(0)).fitted(1, around = true).samples)
    }

    @Test fun `another rate keeps the length and the sound`() {
        val p = Pcm(22_050, ShortArray(22_050 * 2) { 1_000 }).at(44_100)
        assertEquals(1_000, p.ms)
        assertEquals(1_000, p.samples[40_001].toInt())
        assertArrayEquals(shortArrayOf(0, 0, 50, 50, 100, 100, 100, 100), Pcm(1, shortArrayOf(0, 0, 100, 100)).at(2).samples)
    }

    @Test fun `one channel and six become two`() {
        val out = ShortArray(4)
        assertEquals(4, Pcm.stereo(shortArrayOf(7, 8), 2, 1, out, 0))
        assertArrayEquals(shortArrayOf(7, 7, 8, 8), out)
        assertEquals(2, Pcm.stereo(shortArrayOf(1, 2, 3, 4, 5, 6), 6, 6, out, 2))
        assertArrayEquals(shortArrayOf(7, 7, 1, 2), out)
        assertEquals("no more than fits", 0, Pcm.stereo(shortArrayOf(1, 2), 2, 2, out, 4))
    }

    @Test fun `silence`() {
        assertEquals(500, Pcm.silence(44_100, 500).ms)
        assertEquals(0f, Pcm.silence(44_100, 500).peak())
        assertEquals(0f, Pcm.silence(44_100, 500).mono(-1))
    }
}
