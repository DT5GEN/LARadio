package app.smradio.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** The light glass: a narrow strip along the edges and a few flakes and drops; the middle is always clear. */
class LightGlassTest {
    private val w = 384f
    private val h = 832f

    @Test fun `strongest at the edge, softer inwards, nothing past the strip`() {
        val row = (0..200).map { LightGlass.edge(it.toFloat(), h / 2, w, h) }
        assertEquals(1f, row[0], 0.001f)
        for ((a, b) in row.zipWithNext()) assertTrue(b <= a)
        // no visible border: it goes out slowly
        for ((a, b) in row.zipWithNext()) assertTrue("$a $b", a - b < 0.05f)
        assertEquals(0f, LightGlass.edge(LightGlass.BAND_DP, h / 2, w, h), 0f)
        assertTrue("narrow", LightGlass.BAND_DP * 2 < w / 3)
    }

    @Test fun `all four sides alike`() {
        val a = LightGlass.edge(10f, h / 2, w, h)
        assertEquals(a, LightGlass.edge(w - 10f, h / 2, w, h), 0.001f)
        assertEquals(a, LightGlass.edge(w / 2, 10f, w, h), 0.001f)
        assertEquals(a, LightGlass.edge(w / 2, h - 10f, w, h), 0.001f)
    }

    @Test fun `a sixth of the whole glass`() = assertTrue(LightGlass.STRENGTH in 0.15f..0.20f)

    private fun run(fall: Fall, ms: Int = 60_000, look: (LightFall) -> Unit) {
        val f = LightFall(w, h, Random(3))
        repeat(ms / 33) { f.step(33, fall); look(f) }
    }

    @Test fun `few flakes even in the heaviest snow, and they do fall`() {
        var most = 0
        var seen = 0
        run(Fall(0f, 1f)) { f -> most = maxOf(most, f.bits.size); seen += f.bits.count { it.y in 0f..h }; assertTrue(f.bits.all { it.snow }) }
        assertTrue("$most", most in 3..8)
        assertTrue(seen > 0)
    }

    @Test fun `few drops even in a downpour`() {
        var most = 0
        run(Fall(1f, 0f)) { f -> most = maxOf(most, f.bits.size); assertTrue(f.bits.none { it.snow }) }
        assertTrue("$most", most in 2..8)
    }

    @Test fun `a weak rain has fewer than a strong one, sleet has both`() {
        var weak = 0; var strong = 0; var both = false
        run(Fall(0.12f, 0f)) { weak = maxOf(weak, it.bits.size) }
        run(Fall(1f, 0f)) { strong = maxOf(strong, it.bits.size) }
        run(Fall(0.4f, 0.6f)) { f -> both = both || f.bits.any { it.snow } && f.bits.any { !it.snow } }
        assertTrue("$weak $strong", weak in 1 until strong)
        assertTrue(both)
    }

    @Test fun `each goes down and leaves, after the snow the last ones fall out`() {
        val f = LightFall(w, h, Random(5))
        repeat(200) { f.step(33, Fall(0f, 1f)) }
        val one = f.bits.first()
        val y = one.y
        f.step(33, Fall(0f, 1f))
        assertTrue(one.y > y)
        repeat(3000) { f.step(33, Fall.NONE) }
        assertTrue(f.bits.isEmpty())
    }

    @Test fun `a long pause does not throw them over the screen`() {
        val f = LightFall(w, h, Random(5))
        repeat(100) { f.step(33, Fall(1f, 0f)) }
        val was = f.bits.associateWith { it.y }
        f.step(60_000, Fall(1f, 0f))
        for (b in f.bits) was[b]?.let { assertTrue(b.y - it < 60f) }
    }
}
