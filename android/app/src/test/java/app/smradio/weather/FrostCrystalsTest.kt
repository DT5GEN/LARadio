package app.smradio.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.min

/** Frost crystals: feathers grow from the edges; harder frost — longer, more, stars and fine needles. */
class FrostCrystalsTest {
    private val w = 360
    private val h = 780

    private class Count { var n = 0; var stars = 0; var needles = 0; var maxAlphaMiddle = 0f }

    private fun run(frost: Float, style: FrostStyle, seed: Int = 3): Count {
        val c = Count()
        FrostCrystals.generate(w, h, frost, style, seed) { x0, y0, _, _, a, kind ->
            c.n++
            if (kind == FrostCrystals.STAR) c.stars++
            if (kind == FrostCrystals.NEEDLE) c.needles++
            val e = min(min(x0, w - x0), min(y0, h - y0))
            if (e > min(w, h) * 0.4f) c.maxAlphaMiddle = maxOf(c.maxAlphaMiddle, a)
        }
        return c
    }

    @Test fun `no frost, no crystals`() = assertEquals(0, run(0f, FrostStyle.AUTO).n)

    @Test fun `a light frost keeps the middle of the glass clear`() {
        val c = run(0.45f, FrostStyle.AUTO)
        assertTrue(c.n > 100)
        assertTrue(c.maxAlphaMiddle < 0.02f)
    }

    @Test fun `harder frost grows more crystals`() = assertTrue(run(1f, FrostStyle.AUTO).n > run(0.45f, FrostStyle.AUTO).n)

    @Test fun `auto adds stars and fine needles only when the glass is nearly covered`() {
        val light = run(0.45f, FrostStyle.AUTO)
        assertEquals(0, light.stars)
        assertEquals(0, light.needles)
        val hard = run(1f, FrostStyle.AUTO)
        assertTrue(hard.stars > 0 && hard.needles > 0)
    }

    @Test fun `the feather style has no stars, the star style has them at any frost`() {
        assertEquals(0, run(1f, FrostStyle.FERN).stars)
        assertTrue(run(0.45f, FrostStyle.STARS).stars > 0)
    }

    @Test fun `the same glass grows the same frost`() {
        val a = ArrayList<Float>(); val b = ArrayList<Float>()
        FrostCrystals.generate(w, h, 0.7f, FrostStyle.AUTO, 5) { x0, y0, _, _, _, _ -> a += x0 + y0 }
        FrostCrystals.generate(w, h, 0.7f, FrostStyle.AUTO, 5) { x0, y0, _, _, _, _ -> b += x0 + y0 }
        assertEquals(a, b)
    }

    @Test fun `the matte haze is thick at the edges and fades smoothly to nothing`() {
        val edge = FrostCrystals.haze(2f, 400f, w.toFloat(), h.toFloat(), 0.45f, FrostStyle.AUTO, 0.5f)
        val near = FrostCrystals.haze(60f, 400f, w.toFloat(), h.toFloat(), 0.45f, FrostStyle.AUTO, 0.5f)
        val middle = FrostCrystals.haze(180f, 400f, w.toFloat(), h.toFloat(), 0.45f, FrostStyle.AUTO, 0.5f)
        assertTrue(edge > near && near > middle)
        assertEquals(0f, middle)
    }
}
