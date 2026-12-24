package app.smradio.weather

import java.util.Random
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The drops run where the phone is tilted. */
class DropsTiltTest {
    private val w = 360f
    private val h = 780f

    /** a glass with only [d] on it: too little mist for drops of its own */
    private fun one(d: LiveDrops.Drop, seed: Long = 1) = LiveDrops(w, h, Random(seed)).apply { put(d) }
    private fun LiveDrops.go(ms: Int, each: () -> Unit = {}) = repeat(ms / 33) { step(33); each() }

    @Test fun `a big drop runs, a small one holds on`() {
        val big = LiveDrops.Drop(100f, 100f, 12f)
        val small = LiveDrops.Drop(250f, 100f, 1.5f)
        val g = one(big).apply { put(small) }
        g.go(1_500)
        assertTrue("${big.y}", big.y > 130f)
        assertEquals(100f, small.y, 0.01f)
    }

    @Test fun `it goes where the phone is tilted, and turns smoothly with it`() {
        for ((x, y) in listOf(1f to 0f, -1f to 0f, 0f to -1f, 0.7f to 0.7f)) {
            val d = LiveDrops.Drop(w / 2, h / 2, 12f)
            val g = one(d)
            g.pull(x, y)
            g.go(1_200)
            val dx = d.x - w / 2; val dy = d.y - h / 2
            assertTrue("$x $y: $dx $dy", dx * x + dy * y > 25 && hypot(dx, dy) * 0.93f < dx * x + dy * y)
        }
        // straight down, then to the right: the way bends, it has no corner
        val d = LiveDrops.Drop(100f, 200f, 12f)
        val g = one(d)
        g.go(700)
        g.pull(1f, 0f)
        val angles = ArrayList<Float>()
        g.go(1_200) { angles += atan2(d.vy, d.vx) }
        assertTrue("$angles", angles.last() < 0.35f)
        assertTrue("$angles", angles.zipWithNext { a, b -> a - b }.max() < 0.45f)
    }

    // it sticks and gives way at random: the same is asked of ten of them together
    @Test fun `tilting the phone round leads a drop round`() {
        var away = 0f
        var end = 0f
        for (seed in 1L..10L) {
            val d = LiveDrops.Drop(w / 2, h / 3, 14f)
            val g = one(d, seed)
            var i = 0
            val seen = ArrayList<Pair<Float, Float>>()
            g.go(6_000) { val a = i++ * 33 / 6_000f * 2 * PI; g.pull(0.8f * cos(a).toFloat(), 0.8f * sin(a).toFloat()); seen += d.x to d.y }
            assertTrue("still there", d in g.drops)
            away += seen.maxOf { hypot(it.first - w / 2, it.second - h / 3) }
            end += hypot(d.x - w / 2, d.y - h / 3)
            val t = g.trails.first().points
            assertTrue("the track bends with the way", t.filterIndexed { k, _ -> k % 2 == 0 }.let { it.max() - it.min() } > 50)
        }
        assertTrue("they went ${away / 10} dp away and came back to ${end / 10}", away > 500 && end < away * 0.67f)
    }

    @Test fun `half tilted it crawls, lying it stands`() {
        fun way(tilt: Float): Float {
            return (1L..10L).map { seed ->
                val d = LiveDrops.Drop(w / 2, 100f, 14f)
                one(d, seed).apply { pull(0f, tilt); go(500); d.y = 100f; go(1_500) }
                d.y - 100f
            }.average().toFloat()
        }
        assertTrue("${way(1f)} ${way(0.7f)}", way(1f) > way(0.7f) * 2 && way(0.7f) > 5)
        val d = LiveDrops.Drop(w / 2, 100f, 14f)
        val g = one(d)
        g.go(500)
        g.pull(0.02f, 0.03f)
        g.go(1_500)
        val y = d.y
        g.go(3_000)
        assertEquals(y, d.y, 0.01f)
        assertFalse("no frames for a phone on the table", g.moving)
    }

    @Test fun `it leaves the glass over any edge`() {
        for ((x, y) in listOf(1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f)) {
            val d = LiveDrops.Drop(w / 2, h / 2, 12f)
            val g = one(d)
            g.pull(x, y)
            // fed on the way: a long way eats a drop up
            g.go(12_000) { if (d in g.drops) d.volume = 12f * 12f * 12f }
            assertFalse("$x $y: ${d.x} ${d.y}", d in g.drops)
            assertFalse(g.moving && g.drops.none { it.running })
        }
    }

    @Test fun `two that touch become one little by little, no water is lost`() {
        val a = LiveDrops.Drop(100f, 100f, 2f)
        val b = LiveDrops.Drop(103f, 100f, 1.6f)
        val g = one(a).apply { put(b); pull(0f, 0f) }
        val before = a.volume + b.volume
        g.step(33)
        assertEquals(before, a.volume, 0.001f)
        assertEquals("the water is counted once", before, g.drops.map { it.volume }.sum(), 0.001f)
        assertTrue("not in a leap: ${a.r}", a.r < 2.2f && b in g.drops)
        assertTrue(g.moving)
        g.go(1_000)
        assertFalse(b in g.drops)
        assertEquals("it lies where the water was", 101f, a.x, 0.4f)
        assertEquals(Math.cbrt(before.toDouble()).toFloat(), a.r, 0.05f)
        assertFalse(g.moving)
    }
}
