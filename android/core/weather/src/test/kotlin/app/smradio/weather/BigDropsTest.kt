package app.smradio.weather

import java.util.IdentityHashMap
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The drops are as big as on the picture of the task: a few are real lenses, and they do not hide the names for long. */
class BigDropsTest {
    private val w = 384f
    private val h = 832f
    private fun glass(fall: Fall, seed: Long, fog: Float = 0f) = LiveDrops(w, h, Random(seed)).apply { this.fall = fall; this.fog = fog }
    private fun LiveDrops.still() = drops.filter { !it.running }
    private fun LiveDrops.big() = still().count { it.r in 8f..14f }
    private fun LiveDrops.middle() = still().count { it.r >= 4f && it.r < 8f }

    /** how many big and middle ones stand on the glass, on the average of two minutes on six glasses */
    private fun seen(code: Int): Pair<Double, Double> {
        var big = 0.0; var middle = 0.0; var n = 0
        for (seed in 1L..6L) {
            val g = glass(Fall.of(code), seed)
            repeat(150_000 / 50) { i -> g.step(50); if (i * 50 >= 30_000 && i % 20 == 0) { big += g.big(); middle += g.middle(); n++ } }
        }
        return big / n to middle / n
    }

    @Test fun `a downpour - five to eight big ones and fifteen to twenty middle ones`() {
        val (big, middle) = seen(82)
        assertTrue("$big $middle", big in 5.0..8.0 && middle in 15.0..20.0)
    }

    @Test fun `the big ones of a downpour are of all sizes up to thirteen`() {
        val sizes = ArrayList<Float>()
        for (seed in 1L..6L) {
            val g = glass(Fall(1f, 0f), seed)
            repeat(2_400) { i -> g.step(50); if (i > 600 && i % 20 == 0) g.still().filterTo(ArrayList()) { it.r >= 8f }.forEach { sizes += it.r } }
        }
        assertTrue("a third is over ten: ${sizes.count { it > 10f }} of ${sizes.size}", sizes.count { it > 10f } > sizes.size / 3)
        assertTrue("${sizes.max()}", sizes.max() in 11.5f..14f)
    }

    @Test fun `rain - two to four big ones and eight to twelve middle ones`() {
        val (big, middle) = seen(63)
        assertTrue("$big $middle", big in 2.0..4.0 && middle in 8.0..12.0)
    }

    @Test fun `drizzle - only small ones and a couple of middle ones`() {
        val (big, middle) = seen(53)
        assertTrue("$big $middle", big < 0.2 && middle in 1.0..3.0)
    }

    @Test fun `mist - two or three big ones`() {
        var big = 0.0; var n = 0; var most = 0
        for (seed in 1L..6L) {
            val g = glass(Fall.NONE, seed, fog = 0.8f)
            repeat(400) { i -> g.step(1_000); if (i >= 60) { big += g.big(); most = maxOf(most, g.big()); n++ } }
        }
        assertTrue("${big / n}, at most $most", big / n in 1.7..3.2 && most <= 5)
    }

    @Test fun `the first big ones come in fifteen seconds, mostly by flowing together`() {
        for (seed in 1L..10L) {
            val g = glass(Fall(1f, 0f), seed)
            var ms = 0
            while (g.drops.none { it.r >= 8f } && ms < 60_000) { g.step(50); ms += 50; assertTrue("born small", g.drops.none { it.r > 7f } || g.merges > 0) }
            assertTrue("seed $seed: $ms", ms <= 15_000)
        }
    }

    @Test fun `a big one does not stand for ever - it runs or dries in forty seconds`() {
        for ((fall, fog, pull) in listOf(Triple(Fall(1f, 0f), 0f, 1f), Triple(Fall(1f, 0f), 0f, 0f), Triple(Fall(0f, 1f), 0f, 1f), Triple(Fall.NONE, 0.8f, 1f))) {
            val g = glass(fall, 3, fog).apply { pull(0f, pull) }
            val since = IdentityHashMap<LiveDrops.Drop, Int>()
            for (ms in 0..240_000 step 100) {
                g.step(100)
                since.keys.retainAll { it in g.drops && it.r >= 8f && !it.running }
                for (d in g.drops) if (d.r >= 8f && !d.running) assertTrue("$fall $fog $pull: ${d.r}", ms - since.getOrPut(d) { ms } <= 40_000)
            }
        }
    }

    @Test fun `each clings to the glass in its own way`() {
        val run = (1L..40L).map { seed ->
            val r = (4..14).first { r ->
                val g = LiveDrops(w, h, Random(seed))
                val d = LiveDrops.Drop(100f, 100f, r.toFloat())
                g.put(d); g.step(33)
                d.running
            }
            r
        }
        assertTrue("$run", run.min() in 6..8 && run.max() in 10..12)
    }

    @Test fun `none is bigger than fourteen, whatever flows together`() {
        val g = LiveDrops(w, h, Random(1)).apply { pull(0f, 0f) }
        repeat(6) { g.put(LiveDrops.Drop(100f + it, 100f, 11f)) }
        repeat(60) { g.step(33) }
        assertEquals(14f, g.drops.maxOf { it.r }, 0.2f)
    }

    @Test fun `the flakes are twelve to twenty-eight across, mostly middle ones, up to twelve at once and apart`() {
        val all = IdentityHashMap<LiveDrops.Flake, Float>()
        var most = 0
        for (seed in 1L..6L) {
            val g = glass(Fall(0f, 1f), seed)
            repeat(90_000 / 50) {
                g.step(50)
                most = maxOf(most, g.flakes.size)
                for (f in g.flakes) all[f] = f.r
            }
        }
        val r = all.values
        assertTrue("$most", most in 10..12)
        assertTrue("${r.min()} ${r.max()}", r.min() >= 6f && r.max() <= 14f)
        assertTrue("middle ones", r.count { it in 8f..12f } > r.size * 0.55)
        assertTrue("a few big ones", r.count { it > 12f } in r.size / 20..r.size / 4)
    }

    @Test fun `snow leaves the screen to be read`() {
        for (seed in 1L..4L) {
            val g = glass(Fall(0f, 1f), seed)
            repeat(180_000 / 100) {
                g.step(100)
                val covered = g.drops.sumOf { 3.14 * it.r * it.r } / (w * h)
                assertTrue("$covered", covered < 0.03)
            }
        }
    }
}
