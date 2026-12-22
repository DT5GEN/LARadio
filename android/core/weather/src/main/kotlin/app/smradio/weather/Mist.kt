package app.smradio.weather

import java.util.Random
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The mist on the weather glass: a suspension of water droplets of a pixel or two that have no colour of their own.
 * They scatter the light of the screen behind them: green by a green button, amber by the clock, almost black over
 * black. Two still pictures make it, multiplied when drawn and added to the screen:
 * [grain] — how much water there is in each pixel (a tile, made once), and
 * [light] — what the screen shines there with (a small blurred copy of it, renewed about once a second).
 */
object Mist {
    /** how long the glass takes to mist over, or to clear */
    const val GROW_MS = 15_000

    /** the fog of [Glass] at which the mist is whole: a very damp day, a real fog is past it */
    private const val FULL_FOG = 0.65f

    /** the mist takes away this part of the picture behind it */
    const val DIM = 0.12f

    /** the most water in one pixel; the average is 1. A tile's byte 255 stands for this much. */
    const val GRAIN_MAX = 2.6f

    /** how uneven the water is: single droplets, and little groups of them */
    private const val FINE = 0.24f
    private const val COARSE = 0.105f

    /** the few droplets that glint like crystals, and how bright they are */
    private const val GLINTS = 0.0045f
    private const val GLINT = 5f

    /** the part of the screen's light that the droplets send on */
    private const val SCATTER = 0.50f

    /** what the room adds, of 1: very little, or the mist turns into a grey filter */
    private val ROOM = floatArrayOf(0.066f, 0.068f, 0.060f)

    /** the light spreads near, wider and widest: how far in dp, and which part of it */
    private val SPREAD_DP = floatArrayOf(2f, 7.5f, 26f)
    private val SPREAD_PART = floatArrayOf(0.22f, 0.30f, 0.48f)

    /** the mist is a little thicker here and thinner there, over so many dp */
    private const val UNEVEN = 0.10f
    private const val UNEVEN_DP = 90f

    /** 0..1: how much of the mist there is for the [fog] of [Glass] */
    fun strength(fog: Float): Float = (fog / FULL_FOG).coerceIn(0f, 1f)

    /** The water in each pixel of a [n]×[n] tile, 0..255 for 0..[GRAIN_MAX]; its opposite edges meet without a seam. */
    fun grain(n: Int, seed: Long): ByteArray {
        val rnd = Random(seed)
        val fine = even(blur(FloatArray(n * n) { abs(rnd.nextGaussian()).pow(1.6).toFloat() }, n, n, 0.55f, wrap = true))
        val coarse = even(blur(FloatArray(n * n) { rnd.nextGaussian().toFloat() }, n, n, 1.1f, wrap = true))
        val glint = blur(FloatArray(n * n) { if (rnd.nextFloat() < GLINTS) 0.35f + 0.65f * rnd.nextFloat() else 0f }, n, n, 0.6f, wrap = true)
        return ByteArray(n * n) {
            val v = 1f + FINE * fine[it] + COARSE * coarse[it] + GLINT * glint[it]
            (v.coerceIn(0.2f, GRAIN_MAX) / GRAIN_MAX * 255f).roundToInt().toByte()
        }
    }

    /**
     * What the mist adds to the screen where the grain is [GRAIN_MAX], from a small copy of the screen ([argb], [cols]×
     * [rows], each pixel of it [cellDp] dp wide). Opaque pixels of the same size.
     */
    fun light(argb: IntArray, cols: Int, rows: Int, cellDp: Float): IntArray {
        val rgb = Array(3) { c ->
            val src = FloatArray(cols * rows) { (argb[it] ushr (16 - 8 * c) and 0xFF) / 255f }
            val sum = FloatArray(cols * rows)
            for (k in SPREAD_DP.indices) {
                val b = blur(src, cols, rows, SPREAD_DP[k] / cellDp, wrap = false)
                for (i in sum.indices) sum[i] += b[i] * SPREAD_PART[k]
            }
            sum
        }
        return IntArray(cols * rows) { i ->
            val k = thickness(i % cols * cellDp, i / cols * cellDp) * GRAIN_MAX
            val r = (rgb[0][i] * SCATTER + ROOM[0]) * k
            val g = (rgb[1][i] * SCATTER + ROOM[1]) * k
            val b = (rgb[2][i] * SCATTER + ROOM[2]) * k
            // too bright for a pixel: all three weaker, so the colour stays
            val top = maxOf(r, g, b, 1f)
            fun part(v: Float) = (v / top * 255f).roundToInt()
            (0xFF shl 24) or (part(r) shl 16) or (part(g) shl 8) or part(b)
        }
    }

    private fun thickness(x: Float, y: Float): Float {
        val u = x / UNEVEN_DP
        val v = y / UNEVEN_DP
        return 1f + UNEVEN * (sin(u + 1.3f * sin(v * 0.7f + 0.4f)) + sin(v * 1.2f + 1.7f * sin(u * 0.6f + 2f))) / 2f
    }

    /** mean 0, deviation 1 */
    private fun even(a: FloatArray): FloatArray {
        val mean = a.average().toFloat()
        val dev = sqrt(a.sumOf { ((it - mean) * (it - mean)).toDouble() } / a.size).toFloat()
        return FloatArray(a.size) { (a[it] - mean) / dev }
    }

    /** A Gaussian blur, first along the rows, then along the columns. Past an edge: the other side, or the edge itself. */
    private fun blur(a: FloatArray, cols: Int, rows: Int, sigma: Float, wrap: Boolean): FloatArray {
        val r = (sigma * 3f).toInt().coerceAtLeast(1)
        val k = FloatArray(r * 2 + 1) { exp(-(it - r) * (it - r) / (2f * sigma * sigma)) }
        val all = k.sum()
        for (i in k.indices) k[i] /= all
        fun near(i: Int, n: Int) = if (wrap) Math.floorMod(i, n) else i.coerceIn(0, n - 1)
        val mid = FloatArray(a.size)
        for (y in 0 until rows) for (x in 0 until cols) {
            var s = 0f
            for (d in -r..r) s += a[y * cols + near(x + d, cols)] * k[d + r]
            mid[y * cols + x] = s
        }
        val out = FloatArray(a.size)
        for (y in 0 until rows) for (x in 0 until cols) {
            var s = 0f
            for (d in -r..r) s += mid[near(y + d, rows) * cols + x] * k[d + r]
            out[y * cols + x] = s
        }
        return out
    }
}
