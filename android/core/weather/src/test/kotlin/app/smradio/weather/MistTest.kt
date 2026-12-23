package app.smradio.weather

import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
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

    private val black = Mist.shine(0f, 0f, 0f)

    @Test fun `over black the mist is almost black`() {
        // what is added to the screen where the grain is 1
        for (c in black) assertTrue("$c", c / Mist.GRAIN_MAX in 0.04f..0.08f)
    }

    @Test fun `by a green button the mist is green, far from it is not`() {
        val by = Mist.shine(0.07f, 0.3f, 0.12f)
        assertTrue("${by[1]} ${by[0]}", by[1] > by[0] * 1.5f && by[1] > black[1] * 1.8f)
        assertTrue("grey: ${black.toList()}", abs(black[1] - black[0]) < 0.025f)
    }

    @Test fun `too bright for a pixel it gets weaker, amber stays amber`() {
        val c = Mist.shine(1f, 0.69f, 0.125f)
        assertEquals(1f, c.max(), 0.001f)
        assertTrue("${c.toList()}", c[1] / c[0] < 0.76f && c[1] > c[2])
    }

    @Test fun `the light is spread near and far, all of it together is one`() {
        assertEquals(1f, Mist.SPREAD.map { it.part }.sum(), 0.001f)
        assertTrue(Mist.SPREAD.map { it.dp }.zipWithNext().all { (a, b) -> b > a * 2 })
    }

    @Test fun `the blur keeps all the light and spreads it as far as it was asked to`() {
        for (spread in listOf(listOf(Mist.Spread(1f, 1f)), listOf(Mist.Spread(0.9f, 0.3f), Mist.Spread(3.2f, 0.48f)))) {
            val code = Mist.blurShader(spread)
            val r = Regex("""int x = -(\d+)""").find(code)!!.groupValues[1].toInt()
            // the bells of the shader: how high, how steep
            val bells = Regex("""([\d.]+) \* exp\(-q \* ([\d.]+)\)""").findAll(code).map { it.groupValues[1].toDouble() to it.groupValues[2].toDouble() }.toList()
            assertEquals(spread.size, bells.size)
            var all = 0.0
            var wide = 0.0
            for (y in -r..r) for (x in -r..r) {
                val w = bells.sumOf { (high, steep) -> high * exp(-(x * x + y * y) * steep) }
                all += w
                wide += w * x * x
            }
            assertEquals("all the light", 1.0, all, 0.001)
            val asked = spread.sumOf { (it.part * it.dp * it.dp).toDouble() } / spread.sumOf { it.part.toDouble() }
            assertEquals("as wide as asked", asked, wide, asked * 0.12)
        }
    }

    @Test fun `the numbers of the shader have a point in every language`() {
        val was = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ru"))
            assertTrue(!Regex("""\d,\d""").containsMatchIn(Mist.lightShader(Mist.Spread(1f, 1f)) + Mist.blurShader(Mist.SPREAD)))
        } finally {
            Locale.setDefault(was)
        }
    }

    @Test fun `the plain colour matrix of Android 12 has the same room and never cuts a colour off`() {
        val m = Mist.matrix()
        fun out(vararg rgb: Float) = FloatArray(3) { r -> (0..2).map { m[r * 5 + it] * rgb[it] }.sum() + m[r * 5 + 4] / 255f }
        assertArrayEquals(black, out(0f, 0f, 0f), 0.001f)
        assertTrue(out(1f, 1f, 1f).all { it <= 1.001f })
        val amber = out(1f, 0.69f, 0.125f)
        assertTrue("${amber.toList()}", amber[1] / amber[0] < 0.76f)
        assertEquals("opaque", 255f, m[19], 0f)
    }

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
