package app.smradio.weather

import java.util.Random
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rain and snow on the glass by the code of the weather. */
class RainSnowTest {
    private val w = 384f
    private val h = 832f
    private fun glass(rain: Float = 0f, snow: Float = 0f, seed: Long = 1) = LiveDrops(w, h, Random(seed)).apply { fall = Fall(rain, snow) }
    private fun LiveDrops.go(ms: Int, dt: Long = 33, each: () -> Unit = {}) = repeat((ms / dt).toInt()) { step(dt); each() }

    @Test fun `the code of the weather says what falls and how hard`() {
        assertTrue(Fall.of(51).rain > 0 && Fall.of(51).snow == 0f)
        for (codes in listOf(listOf(51, 53, 55, 61, 63, 65, 82), listOf(80, 81, 82), listOf(63, 95))) codes.map { Fall.of(it).rain }.zipWithNext { a, b -> assertTrue("$codes", b > a) }
        for (codes in listOf(listOf(71, 73, 75), listOf(85, 86))) codes.map { Fall.of(it).snow }.zipWithNext { a, b -> assertTrue("$codes", b > a) }
        for (c in listOf(71, 73, 75, 77, 85, 86)) assertEquals("$c", 0f, Fall.of(c).rain)
        for (c in listOf(56, 57, 66, 67)) assertTrue("wet snow $c", Fall.of(c).rain > 0 && Fall.of(c).snow > 0)
        for (c in listOf(0, 1, 2, 3, 45, 48, -1)) assertEquals("$c", Fall.NONE, Fall.of(c))
        for (c in 0..99) if (WeatherCodes.sky(c) in listOf(Sky.DRIZZLE, Sky.RAIN, Sky.STORM, Sky.SNOW, Sky.SLEET)) assertTrue("$c", Fall.of(c) != Fall.NONE)
    }

    @Test fun `while it rains or snows there is no mist, the frost is as it was`() {
        val rain = Glass.of(WeatherNow(8.0, 97, 63, true, true))
        assertEquals(0f, rain.fog, 0f)
        assertEquals(Fall.of(63), rain.fall)
        val snow = Glass.of(WeatherNow(-5.0, 97, 73, true, true))
        assertEquals(0f, snow.fog, 0f)
        assertEquals(Glass.of(WeatherNow(-5.0, 50, 3, true, false)).frost, snow.frost, 0f)
        assertTrue(Glass.of(WeatherNow(8.0, 97, 3, true, false)).fog > 0.3f)
        assertEquals(Fall.of(TestFall.SNOW.code), Glass.of(TestWeather(-3.0, 60, false, TestFall.SNOW)).fall)
        assertEquals(Fall.NONE, Glass.of(TestWeather(-3.0, 60, false)).fall)
    }

    @Test fun `drizzle, rain, downpour - more drops and bigger ones`() {
        fun seen(code: Int): Triple<Double, Double, Int> {
            var n = 0.0; var big = 0.0; var steps = 0; var runs = 0
            for (seed in 1L..3L) {
                val g = LiveDrops(w, h, Random(seed)).apply { fall = Fall.of(code) }
                g.go(60_000) { if (steps++ % 30 == 0) { n += g.drops.size; big += g.drops.count { it.r > 3f } } }
                runs += g.runs
            }
            return Triple(n / steps, big / steps, runs)
        }
        val (drizzle, rain, storm) = listOf(51, 63, 82).map(::seen)
        assertTrue("$drizzle $rain $storm", rain.first > drizzle.first * 1.3 && storm.second > rain.second && rain.second > drizzle.second)
        assertTrue("$drizzle $rain $storm", storm.third > rain.third * 1.3 && rain.third > drizzle.third)
    }

    @Test fun `big drops are few - the names under them can be read`() {
        val g = glass(rain = 1f)
        g.go(90_000) {
            assertTrue(g.drops.size <= LiveDrops.MAX)
            val covered = g.drops.sumOf { 3.14 * it.r * it.r } / (w * h)
            assertTrue("$covered of the screen", covered < 0.05)
            assertTrue(g.drops.count { it.r > 4.5f } <= 12)
        }
    }

    @Test fun `when the rain is over the glass dries`() {
        val g = glass(rain = 0.6f)
        g.go(20_000)
        g.fall = Fall.NONE
        assertFalse(g.empty)
        g.go(180_000, dt = 200)
        assertTrue("${g.drops.size}", g.empty)
    }

    @Test fun `a finger wipes the drops off`() {
        val g = LiveDrops(w, h, Random(1))
        for (y in listOf(100f, 140f, 400f)) g.put(LiveDrops.Drop(100f, y, 2f))
        assertTrue(g.wipe(98f, 90f, 103f, 160f))
        assertEquals(listOf(400f), g.drops.map { it.y })
        assertFalse(g.wipe(300f, 90f, 300f, 160f))
    }

    @Test fun `a flake falls the way of gravity, sits down and melts from the tips into a drop`() {
        val g = glass(snow = 1f)
        while (g.flakes.isEmpty()) g.step(33)
        g.fall = Fall.NONE
        val f = g.flakes.first()
        val y = f.y
        assertFalse(f.landed)
        assertTrue(g.moving)
        while (!f.landed && f in g.flakes) g.step(33)
        assertTrue("down: ${f.y - y}", f.y > y + 20)
        val x = f.x; val at = f.y
        var ms = 0
        var melt = 0f
        while (f in g.flakes) {
            g.step(33); ms += 33
            assertTrue(f.melt >= melt); melt = f.melt
            assertTrue("it lies still", abs(f.x - x) + abs(f.y - at) < 0.01f)
        }
        assertTrue("$ms", ms in 8_000..12_100)
        val d = g.drops.minBy { abs(it.x - x) + abs(it.y - at) }
        assertEquals(x, d.x, 0.5f)
        assertEquals("the water that had gathered is the drop", f.water, d.r, 0.2f)
    }

    @Test fun `on a phone that lies the snow comes down onto the glass`() {
        val g = glass(snow = 1f).apply { pull(0f, 0f) }
        while (g.flakes.isEmpty()) g.step(33)
        val f = g.flakes.first()
        val x = f.x; val y = f.y
        while (!f.landed) g.step(33)
        assertTrue(abs(f.x - x) + abs(f.y - y) < 25)
    }

    @Test fun `not more than fourteen flakes, neighbours differ, small ones dry and big ones run`() {
        for (seed in 1L..4L) {
            val g = glass(snow = 1f, seed = seed)
            var most = 0
            g.go(90_000) {
                most = maxOf(most, g.flakes.size)
                for (f in g.flakes) {
                    assertTrue(f.r in 3f..7f)
                    val near = g.flakes.filter { it !== f }.minByOrNull { abs(it.x - f.x) + abs(it.y - f.y) }
                    if (near != null) assertTrue("the same pattern at the same angle", near.pattern != f.pattern || abs(near.angle - f.angle) > 5)
                }
            }
            assertTrue("$most", most in 8..14)
            assertTrue("some run", g.runs > 0)
        }
    }

    @Test fun `the crystal gets shorter, never longer, and is gone at the end`() {
        for (p in 0 until SnowCrystal.PATTERNS) {
            fun reach(melt: Float): Float { var r = 0f; SnowCrystal.draw(p, melt) { _, _, x, y, _ -> r = maxOf(r, x * x + y * y) }; return r }
            val all = (0..10).map { reach(it / 10f) }
            all.zipWithNext { a, b -> assertTrue("$all", b <= a) }
            assertTrue(all.first() in 0.9f..1.3f && all.last() < 0.02f)
        }
    }

    @Test fun `quiet weather costs nothing - no water, no steps`() {
        val g = glass()
        assertTrue(g.empty)
        assertFalse(g.step(1_000))
    }
}
