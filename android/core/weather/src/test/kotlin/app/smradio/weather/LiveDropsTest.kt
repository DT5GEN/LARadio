package app.smradio.weather

import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The big drops of a fogged glass: they grow, merge, and now and then one runs down and leaves a track. */
class LiveDropsTest {
    private val w = 360f
    private val h = 780f
    private fun drops(seed: Long = 1, fog: Float = 0.8f) = LiveDrops(w, h, Random(seed)).apply { this.fog = fog }

    private fun LiveDrops.run(ms: Long, each: (LiveDrops) -> Unit = {}) {
        var t = 0L
        while (t < ms) {
            val dt = if (moving) 33L else LiveDrops.SLOW_MS
            step(dt)
            t += dt
            each(this)
        }
    }

    @Test fun `no fog - no drops`() {
        val d = drops(fog = 0f)
        d.run(60_000)
        assertTrue(d.drops.isEmpty())
        assertFalse(d.moving)
    }

    @Test fun `drops grow`() {
        val d = drops()
        d.step(33)
        val before = d.drops.sumOf { it.r.toDouble() } / d.drops.size
        repeat(4) { d.step(1_000) }
        assertTrue(d.drops.sumOf { it.r.toDouble() } / d.drops.size > before)
    }

    @Test fun `now and then one runs down, not oftener than twice a minute`() {
        for (seed in 1L..5L) {
            val d = drops(seed)
            d.run(300_000)
            assertTrue("seed $seed: ${d.runs} in five minutes", d.runs in 5..12)
        }
    }

    @Test fun `a running drop goes only down, now faster, now slower`() {
        val d = drops()
        val paths = java.util.IdentityHashMap<LiveDrops.Drop, ArrayList<Pair<Float, Float>>>()
        d.run(600_000) { for (x in it.drops) if (x.running) paths.getOrPut(x) { ArrayList() } += x.y to x.vy }
        assertTrue(paths.size > 5)
        for (path in paths.values) path.zipWithNext { a, b -> assertTrue(b.first >= a.first - 0.01f) }
        val v = paths.values.flatten().map { it.second }
        assertTrue("${v.min()} ${v.max()}", v.max() > v.min() * 2)
        assertTrue("they went somewhere", paths.values.maxOf { it.last().first - it.first().first } > 40f)
    }

    @Test fun `it takes the drops on its way and grows by them`() {
        val d = LiveDrops(w, h, Random(1))
        val a = LiveDrops.Drop(100f, 100f, 3f)
        val b = LiveDrops.Drop(101f, 104f, 3f)
        d.put(a); d.put(b)
        // no mist: in one of them would grow besides
        d.step(33)
        repeat(20) { d.step(33) }
        assertEquals("one of the two is left", 1, listOf(a, b).count { it in d.drops })
        // the water is kept: the volumes add up
        assertEquals(3.78f, listOf(a, b).first { it in d.drops }.r, 0.1f)
    }

    @Test fun `the track is clear at first, mists over and is gone, small drops are left on it`() {
        val d = drops()
        d.run(60_000) { if (it.trails.isNotEmpty() && !it.moving) return@run }
        assertTrue(d.trails.isNotEmpty())
        val t = d.trails.last()
        val clear = t.clear
        assertTrue(clear > 0.3f)
        d.run(10_000)
        assertTrue(t.clear < clear || t !in d.trails)
        d.run(100_000)
        assertFalse(t in d.trails)
        assertTrue("beads", d.beads > 0)
    }

    @Test fun `their number does not grow without end`() {
        val d = drops()
        d.run(600_000) {
            assertTrue(it.drops.size <= LiveDrops.MAX)
            assertTrue(it.trails.size <= 12)
        }
    }

    @Test fun `on a thick fog there are only a few of them`() {
        val d = drops()
        d.step(33)
        assertTrue("${d.drops.size}", d.drops.size in 6..20)
    }

    @Test fun `half an hour later there are still only a few, the beads have dried`() {
        for (seed in 1L..5L) {
            val d = drops(seed, fog = 0.64f)
            var most = 0
            d.run(1_800_000) { most = maxOf(most, it.drops.size) }
            assertTrue("seed $seed: $most", most <= 45)
            assertTrue("seed $seed: ${d.drops.size}", d.drops.count { it.r > 1.2f } <= 20)
        }
    }

    @Test fun `when the fog goes, they dry up in two minutes`() {
        val d = drops()
        d.run(30_000)
        d.fog = 0f
        d.run(120_000)
        assertTrue(d.drops.isEmpty() && d.trails.isEmpty())
    }

    // on pause nothing else redraws the screen: every frame of a running drop is paid for (4 ms on the phone)
    @Test fun `the screen rests - under two hundred and fifty steps a minute`() {
        for (seed in 1L..5L) {
            val d = drops(seed, fog = 0.64f)
            var steps = 0
            var all = 0L
            while (all < 600_000) { val dt = if (d.moving) 33L else LiveDrops.SLOW_MS; d.step(dt); all += dt; steps++ }
            assertTrue("seed $seed: ${steps / 10} a minute", steps / 10 < 250)
        }
    }
}
