package app.smradio.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The segment display ("табло") style: which texts it can show, and the unlit segments behind them. */
class SegmentStyleTest {
    @Test fun `a big display keeps a third of the unlit segments and the glow, so its digits read clearly`() {
        val usual = SegmentStyle.light(big = false)
        val big = SegmentStyle.light(big = true)
        assertEquals(0.1f, usual.ghost, 0.001f)
        assertEquals(0.6f, usual.glow, 0.001f)
        assertTrue("unlit segments", big.ghost / usual.ghost in 0.3f..0.4f)
        assertTrue("glow", big.glow / usual.glow in 0.3f..0.4f)
    }

    @Test fun `the unlit segments behind a number are all eights`() {
        assertEquals("888.8", SegmentStyle.ghost("102.0"))
        assertEquals("88:88", SegmentStyle.ghost("14:06"))
        assertEquals("88", SegmentStyle.ghost("20"))
    }

    @Test fun `a minus is a segment too`() {
        assertEquals("-2:15", SegmentStyle.digits("−2:15"))
        assertEquals("88:88", SegmentStyle.ghost("−2:15"))
    }

    @Test fun `only numbers fit a seven-segment display`() {
        assertTrue(SegmentStyle.fits("102.0"))
        assertTrue(SegmentStyle.fits("14:59"))
        assertTrue(SegmentStyle.fits("−11:23"))
        assertFalse(SegmentStyle.fits("1080 AM"))
        assertFalse(SegmentStyle.fits(""))
        assertFalse(SegmentStyle.fits("20с"))
    }

    @Test fun `a stored name reads back, anything else is off`() {
        assertEquals(SegmentStyle.AMBER, SegmentStyle.of("AMBER"))
        assertEquals(SegmentStyle.OFF, SegmentStyle.of(null))
        assertEquals(SegmentStyle.OFF, SegmentStyle.of("PURPLE"))
    }
}
