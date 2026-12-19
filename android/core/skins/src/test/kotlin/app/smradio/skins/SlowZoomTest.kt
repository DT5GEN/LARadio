package app.smradio.skins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The slow move over the big photo: never past the photo's edge, and the loop has no jump. */
class SlowZoomTest {
    private val phases = (0..100).map { it / 100f }

    @Test fun `the photo always covers its frame`() {
        for (seed in 0L..20L) for (t in phases) {
            val z = SlowZoom.at(t, seed)
            assertTrue(z.scale >= 1f)
            assertTrue(abs(z.dx) <= (z.scale - 1f) / 2 + 1e-5f && abs(z.dy) <= (z.scale - 1f) / 2 + 1e-5f)
        }
    }

    @Test fun `the loop ends where it began, with the whole photo`() {
        assertEquals(1f, SlowZoom.at(0f, 3).scale, 1e-4f)
        assertEquals(1f, SlowZoom.at(1f, 3).scale, 1e-4f)
        assertEquals(SlowZoom.MAX_SCALE, SlowZoom.at(0.5f, 3).scale, 1e-4f)
    }

    @Test fun `it moves slowly, without jumps`() {
        for ((a, b) in phases.map { SlowZoom.at(it, 5) }.zipWithNext()) assertTrue(abs(a.scale - b.scale) < 0.01f)
    }

    @Test fun `different photos move different ways`() =
        assertNotEquals(1, (0L..9L).map { SlowZoom.at(0.5f, it).let { z -> z.dx to z.dy } }.toSet().size)
}
