package app.smradio.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** The "glass" mode as plain logic: touches, thawing, ice crumbs, breath, idle — the screen only draws it. */
class GlassSessionTest {
    private fun session() = GlassSession(360f, 780f, random = Random(1))
    private val frost = 0.6f

    @Test fun `a finger held still thaws only after a short moment`() {
        val s = session()
        s.down(180f, 400f, 0)
        assertFalse(s.frame(100, 100, frost, wiping = true).wipe)       // 100 ms: still a tap
        assertTrue(s.frame(100, 200, frost, wiping = true).wipe)        // 200 ms: thawing
        assertTrue(s.wipe.clearAt(180f, 400f) > 0f)
    }

    @Test fun `nothing thaws outside the glass mode or after the finger is lifted`() {
        val s = session()
        s.down(180f, 400f, 0)
        assertFalse(s.frame(100, 300, frost, wiping = false).wipe)
        s.up(300)
        assertFalse(s.frame(100, 500, frost, wiping = true).wipe)
    }

    @Test fun `a small tremble neither scrapes nor stops the thawing`() {
        val s = session()
        s.down(180f, 400f, 0)
        assertFalse(s.move(183f, 402f, 100, frost))
        assertTrue(s.frame(100, 200, frost, wiping = true).wipe)
    }

    @Test fun `a swipe scrapes a path, ice crumbs fall off in a frost`() {
        val s = session()
        s.down(40f, 200f, 0)
        assertTrue(s.move(120f, 200f, 50, 0.6f))
        assertEquals(1f, s.wipe.clearAt(80f, 200f))
        assertEquals(5, s.crumbs.size)
        s.move(200f, 200f, 100, 0.9f)
        assertEquals(12, s.crumbs.size)
    }

    @Test fun `no crumbs from a light frost or a fog`() {
        val s = session()
        s.down(40f, 200f, 0)
        s.move(120f, 200f, 50, 0.3f)
        assertTrue(s.crumbs.isEmpty())
    }

    @Test fun `crumbs fall and are gone within a second or so`() {
        val s = session()
        s.down(40f, 200f, 0)
        s.move(120f, 200f, 50, frost)
        val y0 = s.crumbs.first().y
        assertTrue(s.frame(50, 100, frost, wiping = true).crumbs)
        assertTrue(s.crumbs.first().y > y0 - 10f)
        var t = 100L
        repeat(40) { t += 50; s.frame(50, t, frost, wiping = true) }
        assertTrue(s.crumbs.isEmpty())
        assertFalse(s.frame(50, t + 50, frost, wiping = true).crumbs)
    }

    @Test fun `there are never more than a couple hundred crumbs`() {
        val s = session()
        s.down(0f, 100f, 0)
        var x = 0f
        repeat(100) { x += 7f; s.move(x % 360f, 100f + it, it.toLong(), 0.9f) }
        assertTrue(s.crumbs.size <= GlassSession.MAX_CRUMBS + 7)
    }

    @Test fun `a heard breath fogs the glass, which dries after the breathing stops`() {
        val s = session()
        var t = 0L
        repeat(10) { t += 100; s.heard(t, breathing = true); s.frame(100, t, 0f, wiping = true) }
        assertTrue(s.breath.visible)
        repeat((BreathFog.DRY_MS / 100 + 5).toInt()) { t += 100; s.frame(100, t, 0f, wiping = true) }
        assertFalse(s.breath.visible)
    }

    @Test fun `the glass mode goes idle 20 s after the last touch`() {
        val s = session()
        s.touched(0)
        assertFalse(s.idle(19_000))
        s.down(10f, 10f, 15_000)
        s.up(15_500)
        assertFalse(s.idle(30_000))
        assertTrue(s.idle(35_600))
    }

    @Test fun `the ice does not grow back under a finger`() {
        val s = session()
        s.down(40f, 200f, 0)
        s.move(120f, 200f, 50, frost)
        assertFalse(s.regrow(1_000))
        s.up(100)
        assertTrue(s.regrow(1_000))
    }
}
