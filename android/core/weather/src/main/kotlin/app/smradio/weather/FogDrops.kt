package app.smradio.weather

import java.util.Random
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A fogged-up glass up close: a mist of tiny droplets, some bigger ones as the fog thickens, and in a thick fog
 * (> 0.55) drops that ran down the glass, leaving a clear wavy trail (narrow at the top, wider below) with beads
 * on its edges and a drop at its end. Units are dp; deterministic for a seed (drawn once per change).
 */
object FogDrops {
    class Drop(val x: Float, val y: Float, val r: Float)

    /** A drop that ran down from [y0] to [y1]; its trail wobbles a little. */
    class Trickle(val x: Float, val y0: Float, val y1: Float, val width: Float, private val phase: Float) {
        fun xAt(y: Float) = x + sin(y / 37f + phase) * 3f + sin(y / 11f + phase * 2) * 0.8f
        fun halfWidth(y: Float) = width * (0.35f + 0.65f * ((y - y0) / max(1f, y1 - y0)).coerceIn(0f, 1f))
    }

    class Layout(val drops: List<Drop>, val trickles: List<Trickle>) {
        /** how clear the mist is at ([x], [y]): 0 = fogged, up to 0.85 in a trail (water, not a dry wipe) */
        fun clearAt(x: Float, y: Float): Float {
            var c = 0f
            for (t in trickles) {
                if (y < t.y0 || y > t.y1) continue
                val d = abs(x - t.xAt(y))
                c = max(c, 0.85f * (1f - ((d - t.halfWidth(y)) / 2.2f).coerceIn(0f, 1f)))
            }
            return c
        }
    }

    private fun Random.uni(a: Float, b: Float) = a + nextFloat() * (b - a)

    /** [still]: with the drops that ran down once and stay so; without, [LiveDrops] run over the picture. */
    fun layout(w: Float, h: Float, fog: Float, seed: Int, still: Boolean = true): Layout {
        if (fog <= 0.01f || w <= 0 || h <= 0) return Layout(emptyList(), emptyList())
        // separate sequences: as the fog thickens, the drops already there stay where they were
        var rnd = Random(seed.toLong())
        val trickles = ArrayList<Trickle>()
        val k = if (still) ((fog - 0.55f) / 0.45f).coerceIn(0f, 1f) else 0f
        repeat(Math.round(k * 8)) {
            val x = rnd.uni(12f, w - 12f)
            val y0 = rnd.uni(0f, h * 0.6f)
            trickles += Trickle(x, y0, min(h, y0 + rnd.uni(90f, 420f)), rnd.uni(2.2f, 3.2f), rnd.uni(0f, 6.28f))
        }
        val shape = Layout(emptyList(), trickles)
        rnd = Random(seed * 31L + 1)
        val drops = ArrayList<Drop>()
        // big drops don't overlap (they would have merged): a coarse grid of taken places
        val cell = 2f
        val gw = (w / cell).toInt() + 1
        val gh = (h / cell).toInt() + 1
        val taken = BooleanArray(gw * gh)
        repeat((w * h / 55f * fog).toInt()) {
            val x = rnd.uni(0f, w)
            val y = rnd.uni(0f, h)
            val u = rnd.nextFloat()
            var r = 0.35f + 0.7f * u * u
            if (rnd.nextFloat() < 0.12f * fog) r = 1.2f + rnd.nextFloat() * 1.8f * fog
            if (shape.clearAt(x, y) > 0.1f) return@repeat
            val i = (x / cell).toInt()
            val j = (y / cell).toInt()
            if (r > 0.8f) {
                val rr = (r / cell).toInt() + 1
                var free = true
                for (jj in max(0, j - rr)..min(gh - 1, j + rr)) for (ii in max(0, i - rr)..min(gw - 1, i + rr)) if (taken[jj * gw + ii]) free = false
                if (!free) return@repeat
                for (jj in max(0, j - rr + 1)..min(gh - 1, j + rr - 1)) for (ii in max(0, i - rr + 1)..min(gw - 1, i + rr - 1)) taken[jj * gw + ii] = true
            }
            taken[min(gh - 1, j) * gw + min(gw - 1, i)] = true
            drops += Drop(x, y, r)
        }
        rnd = Random(seed * 31L + 2)
        // beads left on the edges of each trail, and the drop itself at the end
        for (t in trickles) {
            var y = t.y0
            while (true) {
                y += rnd.uni(5f, 14f)
                if (y >= t.y1) break
                if (rnd.nextBoolean()) {
                    val side = if (rnd.nextBoolean()) 1 else -1
                    drops += Drop((t.xAt(y) + side * (t.halfWidth(y) + 1.6f)).coerceIn(0f, w), y, rnd.uni(0.5f, 1.3f))
                }
            }
            drops += Drop(t.xAt(t.y1).coerceIn(0f, w), t.y1 + t.width * 0.7f, t.width + 1.8f)
        }
        return Layout(drops, trickles)
    }
}
