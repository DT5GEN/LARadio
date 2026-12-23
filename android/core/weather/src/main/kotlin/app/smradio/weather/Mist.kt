package app.smradio.weather

import java.util.Locale
import java.util.Random
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The mist on the weather glass: a suspension of water droplets of a pixel or two that have no colour of their own.
 * They scatter the light of the screen behind them: green by a green button, amber by the clock, almost black over
 * black. Two pictures make it, multiplied when drawn and added to the screen:
 * [grain] — how much water there is in each pixel (a still tile, made once), and
 * the light — a small copy of the screen, blurred ([SPREAD]) and turned into what the mist adds ([shine]). The graphics
 * processor makes it anew in every frame that is drawn ([lightShader], [matrix]): a light a moment late is seen at once.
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
    val SPREAD = listOf(Spread(2f, 0.22f), Spread(7.5f, 0.30f), Spread(26f, 0.48f))

    class Spread(val dp: Float, val part: Float)

    /** the mist is a little thicker here and thinner there, over so many dp */
    private const val UNEVEN = 0.10f
    private const val UNEVEN_DP = 90f

    /** 0..1: how much of the mist there is for the [fog] of [Glass] */
    fun strength(fog: Float): Float = (fog / FULL_FOG).coerceIn(0f, 1f)

    /** The water in each pixel of a [n]×[n] tile, 0..255 for 0..[GRAIN_MAX]; its opposite edges meet without a seam. */
    fun grain(n: Int, seed: Long): ByteArray {
        val rnd = Random(seed)
        val fine = even(blur(FloatArray(n * n) { abs(rnd.nextGaussian()).pow(1.6).toFloat() }, n, 0.55f))
        val coarse = even(blur(FloatArray(n * n) { rnd.nextGaussian().toFloat() }, n, 1.1f))
        val glint = blur(FloatArray(n * n) { if (rnd.nextFloat() < GLINTS) 0.35f + 0.65f * rnd.nextFloat() else 0f }, n, 0.6f)
        return ByteArray(n * n) {
            val v = 1f + FINE * fine[it] + COARSE * coarse[it] + GLINT * glint[it]
            (v.coerceIn(0.2f, GRAIN_MAX) / GRAIN_MAX * 255f).roundToInt().toByte()
        }
    }

    /**
     * What the mist adds to the screen where the grain is [GRAIN_MAX] and the blurred screen shines [r], [g], [b] (0..1).
     * Too bright for a pixel: all three weaker, so the colour stays. The same as [lightShader] where the mist is even.
     */
    fun shine(r: Float, g: Float, b: Float): FloatArray {
        val v = floatArrayOf(r, g, b)
        for (i in v.indices) v[i] = (v[i] * SCATTER + ROOM[i]) * GRAIN_MAX
        val top = maxOf(v.max(), 1f)
        return FloatArray(3) { v[it] / top }
    }

    /**
     * The light for the graphics processor (AGSL): the picture blurred by [spread] (in its pixels) and turned into what
     * the mist adds, [shine] with the uneven thickness. `cell`: how wide its pixel is, in dp.
     */
    fun lightShader(spread: Spread): String = blurred(listOf(spread), """
        float2 u = p * cell / $UNEVEN_DP;
        float thick = 1.0 + $UNEVEN * (sin(u.x + 1.3 * sin(u.y * 0.7 + 0.4)) + sin(u.y * 1.2 + 1.7 * sin(u.x * 0.6 + 2.0))) / 2.0;
        float3 v = (sum * $SCATTER + float3(${ROOM.joinToString()})) * thick * $GRAIN_MAX;
        return half4(half3(v / max(max(v.r, v.g), max(v.b, 1.0))), 1.0);""", "uniform float cell;")

    /** Only blurs: the parts of [spread], their dp being pixels here, together one. */
    fun blurShader(spread: List<Spread>): String = blurred(spread, "return half4(half3(sum), 1.0);")

    /**
     * A blur in one pass, for pictures so small that every pixel may look at all its neighbours; [then] what is done
     * with the `sum`. `size`: past it the edge goes on.
     */
    private fun blurred(spread: List<Spread>, then: String, more: String = ""): String {
        val r = ceil(spread.maxOf { it.dp } * 2.5f).toInt()
        val all = spread.map { it.part }.sum()
        val weight = spread.joinToString(" + ") { s ->
            val k = 1f / (2f * s.dp * s.dp)
            var sum = 0f
            for (y in -r..r) for (x in -r..r) sum += exp(-(x * x + y * y) * k)
            "${plain(s.part / all / sum)} * exp(-q * ${plain(k)})"
        }
        return """
            uniform shader content;
            uniform float2 size;
            $more
            half4 main(float2 p) {
                float3 sum = float3(0.0);
                for (int y = -$r; y <= $r; y++) {
                    for (int x = -$r; x <= $r; x++) {
                        float2 d = float2(float(x), float(y));
                        float q = dot(d, d);
                        float2 at = clamp(p + d, float2(0.5), size - float2(0.5));
                        sum += float3(content.eval(at).rgb) * ($weight);
                    }
                }
                $then
            }
        """
    }

    /** a number without an exponent, whatever the language of the phone */
    private fun plain(v: Float) = String.format(Locale.ROOT, "%.8f", v)

    /**
     * [shine] as a colour matrix, for Android 12 that has no shaders of its own. A matrix cannot weaken only what is too
     * bright, it would cut red off and turn amber yellow; so the light of the screen is weaker everywhere.
     */
    fun matrix(): FloatArray {
        val m = FloatArray(20)
        val scale = 1f - ROOM.max() * GRAIN_MAX
        for (i in 0 until 3) {
            m[i * 5 + i] = scale
            m[i * 5 + 4] = ROOM[i] * GRAIN_MAX * 255f
        }
        m[19] = 255f
        return m
    }

    /** mean 0, deviation 1 */
    private fun even(a: FloatArray): FloatArray {
        val mean = a.average().toFloat()
        val dev = sqrt(a.sumOf { ((it - mean) * (it - mean)).toDouble() } / a.size).toFloat()
        return FloatArray(a.size) { (a[it] - mean) / dev }
    }

    /** A Gaussian blur of a [n]×[n] tile, first along the rows, then along the columns; past an edge comes the other side. */
    private fun blur(a: FloatArray, n: Int, sigma: Float): FloatArray {
        val r = (sigma * 3f).toInt().coerceAtLeast(1)
        val k = FloatArray(r * 2 + 1) { exp(-(it - r) * (it - r) / (2f * sigma * sigma)) }
        val all = k.sum()
        for (i in k.indices) k[i] /= all
        fun along(from: FloatArray, step: (Int, Int, Int) -> Int) = FloatArray(n * n) {
            var s = 0f
            for (d in -r..r) s += from[step(it % n, it / n, d)] * k[d + r]
            s
        }
        val rows = along(a) { x, y, d -> y * n + Math.floorMod(x + d, n) }
        return along(rows) { x, y, d -> Math.floorMod(y + d, n) * n + x }
    }
}
