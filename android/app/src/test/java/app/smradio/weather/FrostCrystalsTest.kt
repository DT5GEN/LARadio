package app.smradio.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.min

/**
 * Frost crystals: feathers (a straight stem, short parallel barbs) grow from the edges in dp; harder frost — longer
 * and more of them, "frost flowers" inside; crystals don't grow through each other; the matte ice fades softly.
 */
class FrostCrystalsTest {
    private val w = 360f
    private val h = 780f

    private class Count { var n = 0; var stars = 0; var barbs = 0; var maxAlphaMiddle = 0f; var outside = 0 }

    private fun run(frost: Float, style: FrostStyle, seed: Int = 3): Count {
        val c = Count()
        FrostCrystals.generate(w, h, frost, style, seed) { x0, y0, x1, y1, a, kind ->
            c.n++
            if (kind == FrostCrystals.STAR) c.stars++
            if (kind == FrostCrystals.TWIG) c.barbs++
            if (x1 < 0 || y1 < 0 || x1 > w || y1 > h) c.outside++
            val e = min(min(x0, w - x0), min(y0, h - y0))
            if (e > min(w, h) * 0.4f) c.maxAlphaMiddle = maxOf(c.maxAlphaMiddle, a)
        }
        return c
    }

    @Test fun `no frost, no crystals`() = assertEquals(0, run(0f, FrostStyle.AUTO).n)

    @Test fun `a light frost keeps the middle of the glass clear`() {
        val c = run(0.4f, FrostStyle.AUTO)
        assertTrue(c.n > 500)
        assertEquals(0f, c.maxAlphaMiddle)
    }

    @Test fun `feathers are mostly barbs off a stem`() {
        val c = run(0.7f, FrostStyle.FERN)
        assertTrue(c.barbs > c.n / 2)
    }

    @Test fun `crystals stay on the glass`() = assertEquals(0, run(1f, FrostStyle.AUTO).outside)

    @Test fun `harder frost grows more crystals`() = assertTrue(run(1f, FrostStyle.AUTO).n > run(0.4f, FrostStyle.AUTO).n)

    @Test fun `auto grows frost flowers inside only at a hard frost`() {
        assertEquals(0, run(0.4f, FrostStyle.AUTO).stars)
        assertTrue(run(1f, FrostStyle.AUTO).stars > 0)
    }

    @Test fun `the feather style has no flowers, the star style has them at any frost`() {
        assertEquals(0, run(1f, FrostStyle.FERN).stars)
        assertTrue(run(0.4f, FrostStyle.STARS).stars > 0)
    }

    @Test fun `the same glass grows the same frost`() {
        val a = ArrayList<Float>(); val b = ArrayList<Float>()
        FrostCrystals.generate(w, h, 0.7f, FrostStyle.AUTO, 5) { x0, y0, _, _, _, _ -> a += x0 + y0 }
        FrostCrystals.generate(w, h, 0.7f, FrostStyle.AUTO, 5) { x0, y0, _, _, _, _ -> b += x0 + y0 }
        assertEquals(a, b)
    }

    @Test fun `the matte ice is thick at the edge and fades softly over a wide band`() {
        fun at(x: Float) = FrostCrystals.haze(x, 400f, w, h, 0.4f, FrostStyle.AUTO, 0.5f)
        // reach = 0.4 * 360 * 0.62 ≈ 89 dp; the ice goes on to 1.5 reach ≈ 134 dp
        assertTrue(at(1f) > at(40f) && at(40f) > at(90f) && at(90f) > at(120f))
        assertTrue(at(120f) > 0f)
        assertEquals(0f, at(180f))
        // no cliff: neighbouring points differ only a little
        var x = 0f
        while (x < 180f) { assertTrue(at(x) - at(x + 4f) < 0.03f); x += 4f }
    }
}
