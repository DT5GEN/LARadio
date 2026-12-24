package app.smradio.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A drop lies on the screen and works as a magnifying glass. */
class WaterLensTest {
    @Test fun `in the middle the picture stands upright and is half as big again`() {
        for (q in listOf(0.05f, 0.2f, 0.4f)) assertEquals(1.5f, q / WaterLens.source(q), 0.03f)
    }

    @Test fun `the edge squeezes in what lies beside the drop`() {
        assertTrue("${WaterLens.source(1f)}", WaterLens.source(1f) in 1.3f..2f)
        val steps = (0..20).map { WaterLens.source(it / 20f) }
        steps.zipWithNext { a, b -> assertTrue("never back: $steps", b >= a) }
    }

    @Test fun `water is seen exactly to the radius of a drop alone`() {
        assertEquals(WaterLens.EDGE, WaterLens.depth(1f), 0.001f)
        assertTrue(WaterLens.depth(0.9f) > WaterLens.EDGE && WaterLens.depth(1.1f) < WaterLens.EDGE)
        assertEquals(0f, WaterLens.depth(WaterLens.SPREAD), 0.001f)
    }

    @Test fun `two drops that come near reach for each other before they touch`() {
        // between them, each a little further than its edge
        assertTrue(2 * WaterLens.depth(1.1f) > WaterLens.EDGE)
        assertTrue(2 * WaterLens.depth(1.3f) < WaterLens.EDGE)
    }
}
