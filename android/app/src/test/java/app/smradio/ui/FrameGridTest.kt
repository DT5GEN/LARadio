package app.smradio.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The bars, the old screen and the breathing word share their frames (D-280). */
class FrameGridTest {
    private fun moments(everyMs: Long, from: Long): Set<Long> {
        var now = from
        return generateSequence { now += FrameGrid.untilNext(now, everyMs); now }.takeWhile { it < 1_320_000 + from }.toSet()
    }

    @Test fun `each keeps its own pace from whatever moment it starts`() {
        for (every in listOf(44L, 66L, 132L)) for (from in listOf(0L, 7L, 1_000_003L)) {
            val at = moments(every, from).toList()
            assertTrue(at.zipWithNext().all { (a, b) -> b - a == every })
            assertTrue(at.first() - from in 1..every)
        }
    }

    @Test fun `small bars and the breath add no frame to those of the old screen`() {
        val crt = moments(66, 5)
        assertTrue(crt.containsAll(moments(SIDE_BARS_REST_MS, 31)))
        assertTrue(crt.containsAll(moments(Breath.STEP_MS, 90).filter { it > 66 }))
        // and upright a third of the frames is common: thirty a second where there were thirty-eight
        assertEquals(30.3, (crt + moments(44, 11)).size / 1_320.0, 0.1)
    }
}
