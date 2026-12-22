package app.smradio.weather

import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The mist on the glass: a fine still suspension of water, lit by what the screen behind it shows. */
class MistTest {
    private val n = 256
    private val tile = Mist.grain(n, seed = 7)
    private fun at(x: Int, y: Int) = (tile[Math.floorMod(y, n) * n + Math.floorMod(x, n)].toInt() and 0xFF) / 255f * Mist.GRAIN_MAX

    @Test fun `the grain is around one, neither thicker nor thinner than the mist itself`() {
        var sum = 0f
        for (y in 0 until n) for (x in 0 until n) sum += at(x, y)
        assertEquals(1f, sum / (n * n), 0.06f)
    }

    @Test fun `the particles are one or two pixels, not blobs`() {
        fun alike(d: Int): Double {
            var a = 0.0; var b = 0.0
            for (y in 0 until n) for (x in 0 until n) { a += (at(x, y) - 1.0) * (at(x + d, y) - 1.0); b += (at(x, y) - 1.0) * (at(x, y) - 1.0) }
            return a / b
        }
        assertTrue("${alike(5)}", abs(alike(5)) < 0.05)
    }

    @Test fun `a few of them glint, fewer than one in fifty pixels`() {
        val bright = (0 until n * n).count { at(it % n, it / n) > 2.2f } / (n * n).toFloat()
        assertTrue("$bright", bright in 0.001f..0.02f)
    }

    @Test fun `the tile has no seam`() {
        fun step(x: Int) = (0 until n).sumOf { abs(at(x, it) - at(x + 1, it)).toDouble() } / n
        val inside = (20..60).map(::step).average()
        assertEquals(inside, step(n - 1), inside * 0.35)
    }

    @Test fun `the same seed gives the same grain`() = assertArrayEquals(tile, Mist.grain(n, seed = 7))

    private val cols = 45
    private val rows = 97
    private val green = 0xFF3CFF64.toInt()
    private fun screen(at: (Int, Int) -> Int) = IntArray(cols * rows) { at(it % cols, it / cols) }
    private fun r(c: Int) = c shr 16 and 0xFF
    private fun g(c: Int) = c shr 8 and 0xFF
    private fun b(c: Int) = c and 0xFF

    @Test fun `over black the mist is almost black`() {
        val m = Mist.light(screen { _, _ -> 0xFF000000.toInt() }, cols, rows, cellDp = 8f)
        // what is added to the screen where the grain is 1
        for (c in m) assertTrue("${g(c)}", g(c) * Mist.GRAIN_MAX / 255f in 0.04f..0.08f)
    }

    @Test fun `by a green button the mist is green, far from it is not`() {
        val m = Mist.light(screen { x, y -> if (y in 10..14 && x in 10..34) green else 0xFF000000.toInt() }, cols, rows, cellDp = 8f)
        val by = m[16 * cols + 22]
        val far = m[90 * cols + 22]
        assertTrue("${g(by)} ${r(by)}", g(by) > r(by) * 1.5f)
        assertTrue(g(by) > g(far) * 1.8f)
        assertTrue("grey: ${g(far)} ${r(far)}", abs(g(far) - r(far)) < 6)
    }

    @Test fun `the light keeps the colours in their places`() {
        val m = Mist.light(screen { _, _ -> 0xFFFFB020.toInt() }, cols, rows, cellDp = 8f)
        val c = m[40 * cols + 20]
        assertTrue(r(c) > g(c) && g(c) > b(c))
    }

    @Test fun `every pixel of the light is opaque`() =
        assertTrue(Mist.light(screen { _, _ -> green }, cols, rows, cellDp = 8f).all { it ushr 24 == 255 })

    @Test fun `a real fog is the whole mist, a damp day a part of it`() {
        assertEquals(0f, Mist.strength(0f), 0f)
        assertEquals(1f, Mist.strength(Glass.of(5.0, 80, Sky.FOG, false).fog), 0.01f)
        assertTrue(Mist.strength(Glass.of(5.0, 80, Sky.CLOUDY, true).fog) in 0.3f..0.6f)
        assertEquals(1f, Mist.strength(1f), 0f)
    }

    @Test fun `it comes in fifteen seconds and closes a mark in ninety`() {
        assertEquals(15_000, Mist.GROW_MS)
        assertEquals(90_000L, GlassTouch.REMIST_MS)
    }
}
