package app.smradio.clip

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** Cutting a car out of a photo: what belongs to it, where it stands, the finger that puts the edge right (D-263). */
class CutMaskTest {
    private fun mask(w: Int, h: Int, of: (Int, Int) -> Boolean) = CutMask(w, h).also { m -> for (y in 0 until h) for (x in 0 until w) if (of(x, y)) m[x, y] = 255 }
    /** a body with two wheels under it, the right one [lower]; a window that is seen through */
    private fun car(lower: Int = 0) = mask(300, 160) { x, y ->
        (x in 20..280 && y in 40..110 && !(x in 100..140 && y in 55..75)) || hypot(x - 70f, y - 110f) < 25 || hypot(x - 230f, y - (110f + lower)) < 25
    }

    @Test fun `the biggest piece stays, its windows are filled, other cars are gone`() {
        val m = car().also { for (y in 5..20) for (x in 200..240) it[x, y] = 255 }
        val w = m.whole()
        assertTrue(w.has(120, 65))
        assertFalse(w.has(220, 10))
        assertEquals(CutMask.Box(20, 40, 281, 135), w.box)
        assertTrue(w.count > m.count - 16 * 41)
        assertFalse(w.has(150, 125))
        assertNull(CutMask(5, 5).whole().box)
    }

    @Test fun `it stands on its two wheels, level or not`() {
        for (lower in listOf(0, 12, -10)) {
            val (a, b) = car(lower).feet()
            assertTrue("$lower $a", abs(a.x - 70) < 9 && abs(a.y - 135) < 2)
            assertTrue("$lower $b", abs(b.x - 230) < 9 && abs(b.y - 135 - lower) < 2)
        }
        // nothing that looks like wheels: somewhere under it, not both in one place
        val (a, b) = mask(200, 100) { x, y -> hypot((x - 100f) / 90, (y - 50f) / 40) < 1 }.feet()
        assertTrue(b.x - a.x > 60)
        assertEquals(2, CutMask(10, 10).feet().size)
    }

    @Test fun `seen from its corner it stands on three wheels, from its side on two`() {
        val m = mask(300, 200) { x, y -> (x in 10..290 && y in 40..(130 - (x - 150).coerceAtLeast(0) / 4)) || hypot(x - 45f, y - 130f) < 20 || hypot(x - 160f, y - 140f) < 26 || hypot(x - 270f, y - 105f) < 22 }
        val feet = m.feet()
        assertEquals(3, feet.size)
        for ((f, x) in feet.zip(listOf(45, 160, 270))) assertTrue("$f", abs(f.x - x) < 9)
        assertEquals(2, car().feet().size)
        assertEquals(2, car(12).feet().size)
    }

    @Test fun `a white line around it, but not under it`() {
        val m = car()
        val l = m.lined(4f)
        assertEquals(255, l[150, 37])
        assertEquals(0, l[150, 30])
        assertEquals(255, l[17, 70])
        assertEquals(0, l[10, 70])
        // under the body between the wheels and under a wheel
        assertEquals(0, l[150, 113])
        assertEquals(0, l[70, 137])
        for (i in m.points.indices) assertTrue(l.points[i].toInt() and 255 >= m.points[i].toInt() and 255)
    }

    @Test fun `the finger takes away and brings back, every stroke is undone alone`() {
        val m = car()
        val first = m.points.copyOf()
        val brush = CutBrush(m)
        assertFalse(brush.undoes)
        assertNull(brush.undo())
        brush.begin(); brush.stroke(30f, 60f, 60f, 60f, 8f, back = false); brush.stroke(60f, 60f, 60f, 90f, 8f, back = false); brush.end()
        assertFalse(m.has(45, 60)); assertFalse(m.has(60, 80)); assertTrue(m.has(45, 80))
        val second = m.points.copyOf()
        brush.begin(); brush.stroke(45f, 60f, 45f, 60f, 5f, back = true); brush.end()
        assertTrue(m.has(45, 60)); assertFalse(m.has(56, 60))
        brush.undo(); assertArrayEquals(second, m.points)
        brush.undo(); assertArrayEquals(first, m.points)
        assertFalse(brush.undoes)
        // beyond the picture nothing happens
        assertNull(brush.stroke(-50f, -50f, -40f, -50f, 5f, back = true))
        brush.end()
        assertFalse(brush.undoes)
    }

    @Test fun `a picture without a background is known by what is seen through`() {
        assertTrue(cutAlready(IntArray(100) { if (it < 20) 0 else 255 }))
        assertFalse(cutAlready(IntArray(100) { 255 }))
        assertFalse(cutAlready(IntArray(100)))
        assertFalse(cutAlready(IntArray(0)))
    }
}
