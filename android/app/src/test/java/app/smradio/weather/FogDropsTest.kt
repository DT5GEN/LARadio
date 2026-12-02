package app.smradio.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A fogged-up glass: tiny droplets, bigger ones in a thick fog, drops running down with a clear trail. */
class FogDropsTest {
    private val w = 360f
    private val h = 780f

    @Test fun `no fog, no drops`() {
        val l = FogDrops.layout(w, h, 0f, 7)
        assertTrue(l.drops.isEmpty() && l.trickles.isEmpty())
    }

    @Test fun `thicker fog has more and bigger drops`() {
        val light = FogDrops.layout(w, h, 0.35f, 7)
        val thick = FogDrops.layout(w, h, 0.9f, 7)
        assertTrue(light.drops.size > 300)
        assertTrue(thick.drops.size > light.drops.size)
        assertTrue(thick.drops.maxOf { it.r } > light.drops.maxOf { it.r })
    }

    @Test fun `drops run down only in a thick fog`() {
        assertEquals(0, FogDrops.layout(w, h, 0.45f, 7).trickles.size)
        assertTrue(FogDrops.layout(w, h, 0.9f, 7).trickles.isNotEmpty())
    }

    @Test fun `a running drop leaves a clear trail without droplets`() {
        val l = FogDrops.layout(w, h, 0.9f, 7)
        val t = l.trickles.first()
        val y = (t.y0 + t.y1) / 2
        assertTrue(l.clearAt(t.xAt(y), y) > 0.7f)
        assertEquals(0f, l.clearAt(t.xAt(y) + 30f, y), 0.001f)
        // only the beads on its edges and the drop at its end, nothing in the middle of the trail
        assertTrue(l.drops.none { kotlin.math.abs(it.x - t.xAt(it.y)) < t.halfWidth(it.y) * 0.5f && it.y in t.y0..t.y1 })
    }

    @Test fun `the drops stay on the glass and repeat for the same seed`() {
        val a = FogDrops.layout(w, h, 0.7f, 3)
        val b = FogDrops.layout(w, h, 0.7f, 3)
        assertEquals(a.drops.map { it.x + it.y }, b.drops.map { it.x + it.y })
        assertTrue(a.drops.all { it.x in 0f..w && it.y in 0f..h + 6f })
    }
}
