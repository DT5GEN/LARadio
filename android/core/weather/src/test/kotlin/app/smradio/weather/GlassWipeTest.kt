package app.smradio.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Wiping the weather glass: a swipe scrapes a path, a still finger thaws a spot, the ice grows back slowly. */
class GlassWipeTest {
    private val atMinus5 = Glass.of(-5.0, 70, Sky.CLOUDY, false).frost
    private val hard = 1f

    @Test fun `a new glass has nothing wiped`() {
        val g = GlassWipe(360f, 780f)
        assertTrue(g.isUntouched())
        assertEquals(0f, g.clearAt(100f, 100f))
    }

    @Test fun `a swipe clears its path and nothing far from it`() {
        val g = GlassWipe(360f, 780f)
        assertTrue(g.scrape(40f, 200f, 300f, 200f))
        assertEquals(1f, g.clearAt(170f, 200f))
        assertEquals(1f, g.clearAt(60f, 205f))
        assertEquals(0f, g.clearAt(170f, 300f))
        assertFalse(g.isUntouched())
    }

    @Test fun `a still finger melts the middle at once and the whole spot in about 5 s at minus 5, 10 s in a hard frost`() {
        assertEquals(5000f, GlassWipe.thawMs(atMinus5), 600f)
        assertEquals(10_000f, GlassWipe.thawMs(hard), 1f)
        val g = GlassWipe(360f, 780f)
        repeat(20) { g.thaw(180f, 400f, 100L, atMinus5) }      // 2 s: the middle is through
        assertEquals(1f, g.clearAt(180f, 400f))
        assertTrue(g.clearAt(180f + GlassWipe.THAW_R * 0.9f, 400f) < 0.5f)
        repeat(35) { g.thaw(180f, 400f, 100L, atMinus5) }      // 5.5 s: the whole spot
        assertEquals(1f, g.clearAt(180f + GlassWipe.THAW_R * 0.9f, 400f))
        val h = GlassWipe(360f, 780f)
        repeat(40) { h.thaw(180f, 400f, 100L, hard) }          // 4 s in a hard frost: the middle only
        assertEquals(1f, h.clearAt(180f, 400f))
        assertTrue(h.clearAt(180f + GlassWipe.THAW_R * 0.9f, 400f) < 0.5f)
    }

    @Test fun `the thawed spot is round and grows from the middle`() {
        val g = GlassWipe(360f, 780f)
        repeat(10) { g.thaw(180f, 400f, 100L, atMinus5) }
        assertTrue(g.clearAt(180f, 400f) > g.clearAt(195f, 400f))
        assertEquals(0f, g.clearAt(180f, 460f))
    }

    @Test fun `the ice grows back over a few minutes`() {
        val g = GlassWipe(360f, 780f)
        g.scrape(40f, 200f, 300f, 200f)
        g.regrow(GlassWipe.REGROW_MS / 2)
        assertEquals(0.5f, g.clearAt(170f, 200f), 0.02f)
        g.regrow(GlassWipe.REGROW_MS)
        assertTrue(g.isUntouched())
        assertFalse(g.regrow(1000L))      // nothing left to grow: no redraw needed
    }
}
