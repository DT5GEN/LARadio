package app.smradio.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarqueeTimingTest {
    @Test fun `forward scroll takes as long as reading at the set speed`() =
        assertEquals(4_000L, MarqueeTiming.forwardMs(overflowPx = 400f, pxPerSec = 100f))

    @Test fun `the way back is four times faster`() =
        assertEquals(1_000L, MarqueeTiming.backMs(forwardMs = 4_000))

    @Test fun `very short moves still last long enough to see`() {
        assertEquals(MarqueeTiming.MIN_FORWARD_MS, MarqueeTiming.forwardMs(overflowPx = 5f, pxPerSec = 100f))
        assertEquals(MarqueeTiming.MIN_BACK_MS, MarqueeTiming.backMs(forwardMs = 100))
    }

    @Test fun `the pause before reading is three to four seconds`() =
        assertTrue(MarqueeTiming.START_PAUSE_MS in 3_000L..4_000L)
}
