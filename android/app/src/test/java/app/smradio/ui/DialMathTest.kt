package app.smradio.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The drum of the genre dial: where the genres are on it and how it comes to rest. */
class DialMathTest {
    private fun turn(n: Int, start: Int = 0) = DialTurn(DialStrip(List(n) { 100f + 10 * (it % 3) }), start, dp = 1f)

    /** frames until it stands; the genres that came under the needle */
    private fun DialTurn.run(): List<Int> {
        val seen = mutableListOf(index)
        var stops = 0
        repeat(2_000) {
            if (!moving) return@repeat
            if (step(1 / 60f)) stops++
            if (index != seen.last()) seen += index
        }
        assertFalse("it stands", moving)
        assertTrue("one stop", stops <= 1)
        assertEquals("exactly at a genre", strip.at[index], pos, 0f)
        return seen
    }

    @Test fun `the genres stand side by side and close into a ring`() {
        val s = DialStrip(listOf(60f, 100f, 80f, 70f))
        assertEquals(listOf(30f, 110f, 200f, 275f), s.at.toList())
        assertEquals(310f, s.length, 0f)
        assertEquals("from the last one to the first the short way", 0, s.near(309f))
        assertEquals(3, s.near(-10f))
        assertFalse(DialStrip(listOf(60f, 60f, 60f)).wraps)
    }

    @Test fun `it is a cylinder - narrow, low and dark at the sides`() {
        val r = 170f
        val xs = listOf(0f, 60f, 120f, 180f, 240f).map { DialShape.x(DialShape.turn(it, r), r) }
        assertEquals(0f, xs[0], 0f)
        val steps = xs.zipWithNext { a, b -> b - a }
        assertTrue("$steps", steps.zipWithNext().all { (a, b) -> b < a })
        assertTrue("never past the edge", DialShape.x(DialShape.turn(9_000f, r), r) < r)
        assertEquals(1f, DialShape.high(0f), 0f)
        assertEquals(1f, DialShape.alpha(0f), 0f)
        assertTrue(DialShape.high(1.4f) in 0.8f..0.85f && DialShape.alpha(1.4f) < 0.3f)
        assertEquals("a press finds what is seen there", 120f, DialShape.along(xs[2], r), 0.01f)
    }

    @Test fun `a push carries it past several genres, one after another, and it stops once`() {
        val t = turn(11, 5)
        t.hold()
        repeat(6) { t.drag(-30f, 1 / 60f) }
        t.leave(runs = true)
        val seen = t.run()
        assertTrue("$seen", seen.size > 4)
        assertTrue("$seen", seen.zipWithNext().all { (a, b) -> b == (a + 1) % 11 })
        assertFalse(t.turning)
    }

    @Test fun `let go after a rest it only comes back to the nearest`() {
        val t = turn(11, 5)
        t.hold()
        t.drag(-30f, 1 / 60f)
        t.leave(runs = false)
        assertEquals(listOf(5), t.run())
    }

    @Test fun `three genres have ends, one does not turn`() {
        val three = turn(3)
        three.hold()
        repeat(20) { three.drag(80f, 1 / 60f) }
        assertEquals(three.strip.at[0], three.pos, 0f)
        three.leave(runs = true)
        assertEquals(listOf(0), three.run())
        repeat(20) { three.drag(-80f, 1 / 60f) }
        three.leave(runs = true)
        three.run()
        assertEquals(2, three.index)
        assertFalse("nothing after the last", three.by(1))
        val one = turn(1)
        repeat(5) { one.drag(-80f, 1 / 60f) }
        one.leave(runs = true)
        assertEquals(listOf(0), one.run())
        assertFalse(one.by(1) || one.by(-1))
    }

    @Test fun `a press brings the neighbour, the next one after the last is the first`() {
        val t = turn(11, 10)
        t.hold()
        t.tap(90f, 170f)
        assertEquals(listOf(10, 0), t.run())
        assertTrue(t.by(-1))
        assertEquals(listOf(0, 10), t.run())
    }

    @Test fun `without animations it stands at once, put there it was not turned`() {
        val t = turn(11, 2)
        t.by(1)
        assertTrue(t.jump())
        assertEquals(3, t.index)
        t.put(7)
        assertFalse(t.moving || t.turning)
        assertEquals(7, t.index)
        t.hold(); t.leave(runs = false)
        assertFalse("only touched", t.jump())
    }

    @Test fun `the colours of every theme and of the two lights of the green one`() {
        val c = DialColors.Companion
        val amber = c.of(UiPalette.GREEN, DialLight.AMBER)
        assertEquals(listOf(0xFFFFB000, 0xFF39FF6A, 0xFFFFD98A, 0xFF020904, 0xFFFFB000), amber.hex())
        assertEquals(listOf(0xFF39FF6A, 0xFFFFB000, 0xFF39FF6A, 0xFF020904, 0xFFFFB000), c.of(UiPalette.GREEN, DialLight.GREEN).hex())
        assertEquals(listOf(0xFF5AD7FF, 0xFFFFB000, 0xFF5AD7FF, 0xFF02060B, 0xFFFFB000), c.of(UiPalette.BLUE, DialLight.GREEN).hex())
        assertEquals(listOf(0xFFFF5566, 0xFFFFB000, 0xFFFF7A88, 0xFF0B0203, 0xFFFFB000), c.of(UiPalette.RED, DialLight.AMBER).hex())
        assertEquals(listOf(0xFFFFB238, 0xFFFF6A2B, 0xFFFFD98A, 0xFF0A0602, 0xFFFF6A2B), c.of(UiPalette.AMBER, DialLight.AMBER).hex())
        for (p in UiPalette.entries - UiPalette.GREEN) assertEquals("$p", c.of(p, DialLight.AMBER), c.of(p, DialLight.GREEN))
        assertNotEquals(amber, c.of(UiPalette.GREEN, DialLight.GREEN))
        assertEquals(0xFF808080.toInt(), c.mix(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0.5f))
        assertEquals(DialLight.AMBER, DialLight.of(null))
        assertEquals(DialLight.GREEN, DialLight.of("GREEN"))
    }

    private fun DialColors.hex() = listOf(light, marks, words, bg, needle).map { it.toLong() and 0xFFFFFFFF }

    @Test fun `long turning does not lose the place`() {
        val t = turn(11)
        repeat(40) { repeat(10) { t.drag(-60f, 1 / 60f) }; t.leave(runs = true); t.run() }
        assertTrue(abs(t.pos) <= t.strip.length)
    }
}
