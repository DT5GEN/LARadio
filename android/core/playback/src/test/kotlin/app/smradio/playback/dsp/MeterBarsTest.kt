package app.smradio.playback.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeterBarsTest {
    private val loud = FloatArray(16) { 40f }
    private val silent = FloatArray(16) { MeterScale.NOTHING }

    @Test fun `up at once, down in half a second, the cap waits and falls after`() {
        val bars = MeterBars(16, 8)
        assertTrue(bars.step(loud, 0f, 0.04f))
        assertEquals(8, bars.lit(3))
        repeat(10) { bars.step(silent, 0f, 0.025f) } // a quarter of a second
        assertEquals(5, bars.lit(3))
        assertEquals(8, bars.cap(3))
        repeat(11) { bars.step(silent, 0f, 0.025f) }
        assertEquals(0, bars.lit(3))
        repeat(20) { bars.step(silent, 0f, 0.025f) }
        assertTrue("${bars.cap(3)}", bars.cap(3) in 4..6)
        assertFalse(bars.still)
        repeat(40) { bars.step(silent, 0f, 0.025f) }
        assertTrue(bars.still)
        assertFalse("nothing to draw", bars.step(silent, 0f, 0.025f))
    }

    @Test fun `it falls as fast at any number of looks`() {
        fun after(step: Float): Int { val b = MeterBars(16, 8); b.step(loud, 0f, step); repeat((0.25f / step).toInt()) { b.step(silent, 0f, step) }; return b.lit(0) }
        assertEquals(after(0.01f), after(0.05f))
    }

    @Test fun `eight bars show the louder of two bands`() {
        val bars = MeterBars(8, 6)
        bars.step(FloatArray(16) { if (it == 5) 24f else MeterScale.NOTHING }, 0f, 0.04f)
        assertEquals(listOf(0, 0, 5, 0, 0, 0, 0, 0), List(8) { bars.lit(it) })
    }

    @Test fun `a lower volume lowers them, the limit is seen at any`() {
        val bars = MeterBars(16, 8)
        bars.step(FloatArray(16) { if (it == 0) MeterScale.OVER_DB else 15f }, MeterScale.volumeDb(5, 10), 0.04f)
        assertEquals(8, bars.lit(0))
        assertEquals(4, bars.lit(1))
    }

    @Test fun `less than a segment is nothing to draw`() {
        val bars = MeterBars(16, 8)
        assertTrue(bars.step(FloatArray(16) { 15f }, 0f, 0.001f))
        assertFalse(bars.step(FloatArray(16) { 16f }, 0f, 0.001f))
        assertTrue(bars.step(FloatArray(16) { 18f }, 0f, 0.001f))
    }
}
