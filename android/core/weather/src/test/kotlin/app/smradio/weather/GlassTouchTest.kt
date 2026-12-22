package app.smradio.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A finger using the app touches the glass by the way: a clear spot on the mist, on ice only when held. */
class GlassTouchTest {
    private val g = GlassTouch(360f, 780f)

    /** [ms] of frames, 33 ms each, from [from]; returns the time after them */
    private fun frames(from: Long, ms: Long, frost: Float = 0f, fog: Float = 0f): Long {
        var t = from
        while (t < from + ms) { t += 33; g.frame(33, frost, fog) }
        return t
    }

    @Test fun `a touch leaves a clear spot on a fogged glass at once`() {
        assertTrue(g.down(100f, 200f, fog = 0.8f))
        assertTrue(g.marks.clearAt(100f, 200f) > 0.8f)
        assertEquals(0f, g.marks.clearAt(200f, 200f), 0f)
    }

    @Test fun `a drag leaves a track`() {
        g.down(100f, 200f, fog = 0.8f)
        g.move(100f, 260f, fog = 0.8f)
        g.move(100f, 340f, fog = 0.8f)
        for (y in listOf(200f, 240f, 300f, 340f)) assertTrue("$y", g.marks.clearAt(100f, y) > 0.8f)
    }

    @Test fun `the spot mists over again in about a minute and a half`() {
        g.down(100f, 200f, fog = 0.8f)
        g.up()
        g.frame(60_000, 0f, 0.8f)
        assertTrue("still seen", g.marks.clearAt(100f, 200f) > 0.15f)
        g.frame(35_000, 0f, 0.8f)
        assertTrue(g.marks.isUntouched())
    }

    @Test fun `it stays clear under the finger`() {
        g.down(100f, 200f, fog = 0.8f)
        val was = g.marks.clearAt(100f, 200f)
        frames(0, 10_000, fog = 0.8f)
        assertEquals(was, g.marks.clearAt(100f, 200f), 0f)
    }

    @Test fun `a tap or a scroll leaves nothing on ice`() {
        assertFalse(g.down(100f, 200f, fog = 0f))
        frames(0, 400, frost = 1f)
        g.up()
        g.down(100f, 200f, fog = 0f)
        for (i in 1..30) { g.move(100f, 200f + i * 10, fog = 0f); g.frame(50, 1f, 0f) }
        assertTrue(g.marks.isUntouched())
    }

    @Test fun `a finger held for a second melts the ice`() {
        g.down(100f, 200f, fog = 0f)
        frames(0, 660, frost = 1f)
        assertTrue("not yet", g.marks.isUntouched())
        frames(660, 700, frost = 1f)
        assertTrue(g.marks.clearAt(100f, 200f) > 0.5f)
    }

    @Test fun `a clear glass takes no marks`() {
        assertFalse(g.down(100f, 200f, fog = 0f))
        frames(0, 3_000)
        assertTrue(g.marks.isUntouched())
    }

    @Test fun `it asks for frames only while there is something to do`() {
        assertFalse(g.busy)
        g.down(100f, 200f, fog = 0.8f)
        assertTrue(g.busy)
        g.up()
        assertTrue("mists over", g.busy)
        g.frame(100_000, 0f, 0.8f)
        assertFalse(g.busy)
    }
}
