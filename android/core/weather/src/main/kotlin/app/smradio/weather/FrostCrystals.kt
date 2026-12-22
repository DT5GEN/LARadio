package app.smradio.weather

import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** The look of the frost (chosen in the hidden weather test; [AUTO] by default). */
enum class FrostStyle { AUTO, FERN, STARS, MATTE }

/**
 * Frost crystals the way ice grows on a window: "feathers" start at the frame and grow inward — a nearly straight
 * stem with short parallel barbs at about 60° (wide in the middle of the feather, short at its ends), tiny barbules
 * on the barbs. Crystals compete for the glass: a crystal stops where another one has already grown (an occupancy
 * grid), so a hard frost stays a set of distinct crystals with gaps, not a mess. At a hard frost "frost flowers"
 * (3, 4 or 6 feathers from one point) start inside too.
 *
 * Units are dp (so the pattern has the same size on any screen); the drawing scales them to its pixels.
 * Plain Kotlin, deterministic for a seed: the picture is drawn once per change (see the overlay), not every frame.
 */
object FrostCrystals {
    /** the glass is never quite opaque: the interface must stay readable */
    const val MAX_ALPHA = 0.85f

    /** a feather's stem */
    const val FEATHER = 0
    /** a barb off a stem */
    const val TWIG = 1
    /** the stem of a feather of a frost flower (inside the glass) */
    const val STAR = 2
    /** a tiny barbule on a barb */
    const val NEEDLE = 3

    /** Line width of each kind, in dp. */
    fun width(kind: Int): Float = when (kind) {
        FEATHER, STAR -> 0.8f
        TWIG -> 0.4f
        else -> 0.35f
    }

    /** A line of the picture: from (x0, y0) to (x1, y1) in dp, how opaque, which kind. */
    fun interface Emit {
        fun line(x0: Float, y0: Float, x1: Float, y1: Float, alpha: Float, kind: Int)
    }

    private const val STEP = 1.2f
    private const val CELL = 2f

    private fun smooth(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    private fun Random.uni(a: Double, b: Double) = (a + nextDouble() * (b - a)).toFloat()

    private class Grow(val w: Float, val h: Float, frost: Float, val rnd: Random, val out: Emit) {
        val reach = frost * min(w, h) * 0.62f
        val gw = (w / CELL).toInt() + 1
        val gh = (h / CELL).toInt() + 1
        val occ = IntArray(gw * gh)

        fun edge(x: Float, y: Float) = min(min(x, w - x), min(y, h - y))
        /** the frost thins out softly towards the middle of the glass */
        fun fade(x: Float, y: Float) = 1 - smooth(reach * 0.3f, reach * 1.15f, edge(x, y))
        fun inside(x: Float, y: Float) = x > 0 && y > 0 && x < w && y < h

        fun free(x: Float, y: Float, owner: Int): Boolean {
            val i = (x / CELL).toInt(); val j = (y / CELL).toInt()
            if (i !in 0 until gw || j !in 0 until gh) return false
            val o = occ[j * gw + i]
            return o == 0 || o == owner
        }

        fun mark(x: Float, y: Float, owner: Int) {
            val i = (x / CELL).toInt(); val j = (y / CELL).toInt()
            if (i in 0 until gw && j in 0 until gh && occ[j * gw + i] == 0) occ[j * gw + i] = owner
        }

        /** a straight line of ice until it meets another crystal; returns how many steps it made */
        fun line(owner: Int, sx: Float, sy: Float, ang: Float, length: Float, a0: Float, kind: Int, points: FloatArray?): Int {
            var x = sx; var y = sy
            val n = (length / STEP).toInt()
            val dx = cos(ang) * STEP; val dy = sin(ang) * STEP
            var made = 0
            for (k in 0 until n) {
                val nx = x + dx; val ny = y + dy
                if (!inside(nx, ny) || !free(nx, ny, owner)) break
                val a = a0 * fade(nx, ny)
                if (a < 0.01f) break
                out.line(x, y, nx, ny, a, kind)
                mark(nx, ny, owner)
                x = nx; y = ny
                if (points != null && made * 2 + 1 < points.size) { points[made * 2] = x; points[made * 2 + 1] = y }
                made++
            }
            return made
        }

        fun feather(owner: Int, sx: Float, sy: Float, startAng: Float, length: Float, stemKind: Int, a0: Float = 0.9f) {
            val curve = rnd.uni(-0.004, 0.004)
            val n = (length / STEP).toInt()
            if (n < 2) return
            val barb = rnd.uni(0.10, 0.20) * length
            val ang60 = Math.toRadians(rnd.uni(52.0, 64.0).toDouble()).toFloat()
            val spacing = rnd.uni(1.6, 2.4)
            val twoSided = rnd.nextDouble() < 0.75
            val points = FloatArray(256)
            var x = sx; var y = sy; var ang = startAng; var acc = 0f
            for (k in 0 until n) {
                ang += curve
                val nx = x + cos(ang) * STEP; val ny = y + sin(ang) * STEP
                if (!inside(nx, ny) || !free(nx, ny, owner)) return
                val a = a0 * fade(nx, ny)
                if (a < 0.01f) return
                out.line(x, y, nx, ny, a, stemKind)
                mark(nx, ny, owner)
                x = nx; y = ny
                acc += STEP
                if (acc < spacing) continue
                acc = 0f
                // the feather's outline: wide in the middle, short at both ends
                val t = k / n.toFloat()
                val profile = sin(PI * min(1f, t * 1.15f + 0.08f)).toFloat().coerceAtLeast(0f).pow(0.8f)
                for (side in if (twoSided) intArrayOf(1, -1) else intArrayOf(1)) {
                    val len = barb * profile * rnd.uni(0.75, 1.15)
                    if (len < 1.5f) continue
                    val made = line(owner, x, y, ang + side * ang60, len, a0 * 0.62f, TWIG, points)
                    // tiny barbules along the barb, pointing the way the stem grows
                    for (m in 0 until min(made, points.size / 2)) {
                        if (m % 3 == 2 && m < made - 1) {
                            line(owner, points[m * 2], points[m * 2 + 1], ang, len * 0.18f * (1 - m / made.toFloat()), a0 * 0.55f, NEEDLE, null)
                        }
                    }
                }
            }
        }
    }

    private class Seed(val order: Double, val x: Float, val y: Float, val base: Float, val length: Float, val arms: Int, val onEdge: Boolean)

    /** Grows the frost on a [w]×[h] dp glass; [frost] 0..1. */
    fun generate(w: Float, h: Float, frost: Float, style: FrostStyle, seed: Int, out: Emit) {
        if (frost <= 0.01f || w <= 0 || h <= 0) return
        val g = Grow(w, h, frost, Random(seed.toLong()), out)
        val rnd = g.rnd
        val per = 2 * (w + h)
        val seeds = ArrayList<Seed>()
        // nucleation on the frame of the window: fans of feathers growing inward
        val edgeDensity = when (style) { FrostStyle.MATTE -> 70f; FrostStyle.STARS -> 55f; else -> 40f }
        repeat((per / edgeDensity * (0.5f + frost)).toInt()) {
            val side = rnd.nextInt(4)
            val (x, y) = when (side) {
                0 -> rnd.uni(0.0, w.toDouble()) to 0.5f
                1 -> rnd.uni(0.0, w.toDouble()) to h - 0.5f
                2 -> 0.5f to rnd.uni(0.0, h.toDouble())
                else -> w - 0.5f to rnd.uni(0.0, h.toDouble())
            }
            val base = when (side) { 0 -> PI / 2; 1 -> -PI / 2; 2 -> 0.0; else -> PI }.toFloat()
            seeds += Seed(rnd.nextDouble(), x, y, base, g.reach * rnd.uni(0.55, 1.1), 0, true)
        }
        // inside: frost flowers start on dust and scratches
        val k = when (style) {
            FrostStyle.AUTO -> ((frost - 0.55f) / 0.45f).coerceAtLeast(0f)
            FrostStyle.STARS -> 0.4f + 0.6f * frost
            else -> 0f
        }
        repeat((w * h / 2600f * k).toInt()) {
            val x = rnd.uni(0.0, w.toDouble()); val y = rnd.uni(0.0, h.toDouble())
            val arms = if (style == FrostStyle.STARS) 6 else intArrayOf(3, 4, 6)[rnd.nextInt(3)]
            val order = rnd.nextDouble() * 0.6 + 0.4
            val len = rnd.uni(18.0, 45.0) * (0.6f + frost)
            val base = rnd.uni(0.0, PI)
            if (g.fade(x, y) >= 0.3f) seeds += Seed(order, x, y, base, len, arms, false)
        }
        seeds.sortBy { it.order }
        var owner = 1
        for (s in seeds) {
            if (s.onEdge) {
                repeat(1 + rnd.nextInt(3)) {
                    g.feather(owner++, s.x, s.y, s.base + rnd.uni(-0.6, 0.6), s.length * rnd.uni(0.7, 1.0), FEATHER)
                }
            } else {
                for (j in 0 until s.arms) {
                    g.feather(owner++, s.x, s.y, s.base + j * 2 * PI.toFloat() / s.arms, s.length * rnd.uni(0.6, 1.0), STAR)
                }
            }
        }
    }

    /**
     * The matte ice under the crystals at ([x], [y]) on a [w]×[h] dp glass: thick at the edge, fading softly over a
     * wide band (1.5 × the reach of the crystals) — no sharp border; [grain] 0..1 gives it a frosted look.
     */
    fun haze(x: Float, y: Float, w: Float, h: Float, frost: Float, style: FrostStyle, grain: Float): Float {
        if (frost <= 0.01f) return 0f
        val reach = frost * min(w, h) * 0.62f
        val e = min(min(x, w - x), min(y, h - y))
        val t = (e / (reach * 1.5f)).coerceIn(0f, 1f)
        val level = if (style == FrostStyle.MATTE) 0.42f else 0.32f
        return (1 - t).pow(1.6f) * level * (0.75f + 0.25f * grain) * (0.4f + 0.6f * frost)
    }
}
