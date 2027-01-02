package app.smradio.playback.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Sixteen narrow filters with a rectifier behind each, as in the analysers of the eighties: a hundred times a second the
 * level of every band goes into the [trail] with the time of its sound. Low bands answer later than high ones; that is known
 * and taken back.
 */
class BandMeter(private val rate: Int, private val trail: LevelTrail) {
    private val hop = (rate / HOPS_S).coerceAtLeast(1)
    private val x = DoubleArray(hop)
    private val y = DoubleArray(hop)
    private var n = 0
    private var overs = false
    private var hops = 0L
    private var startUs = 0L
    private val level = DoubleArray(MeterScale.BANDS)
    private val db = FloatArray(MeterScale.BANDS)
    private val bands = edges(rate).let { e -> Array(MeterScale.BANDS) { Band(e[it], e[it + 1], rate) } }

    /** What comes next sounds at [us]. */
    fun at(us: Long) {
        startUs = us
        hops = 0
        n = 0
        overs = false
    }

    /** [over]: the equalizer had no more room for this one */
    fun add(sample: Double, gainDb: Float, over: Boolean = false) {
        x[n++] = sample
        if (over) overs = true
        if (n == hop) measure(gainDb)
    }

    private fun measure(gainDb: Float) {
        n = 0
        trail.begin(startUs + hops++ * hop * 1_000_000L / rate)
        var loudest = 0
        for (b in bands.indices) {
            val band = bands[b]
            val power = band.power(x, y)
            level[b] += (power - level[b]) * (if (power > level[b]) UP else DOWN)
            db[b] = (10 * log10(level[b] + 1e-12)).toFloat() + band.offsetDb + gainDb
            if (db[b] > db[loudest]) loudest = b
        }
        if (overs) db[loudest] = MeterScale.OVER_DB
        overs = false
        for (b in bands.indices) trail.set(bands[b].late, b, db[b])
        trail.publish()
    }

    /** A band from [lo] to [hi] Hz: a Butterworth filter of two links. */
    private class Band(lo: Double, hi: Double, rate: Int) {
        private val a1 = DoubleArray(2)
        private val a2 = DoubleArray(2)
        private var gain = 1.0
        private val z = DoubleArray(4)
        /** by how many steps what it says is behind the sound */
        val late = (ANSWER / (hi - lo) * HOPS_S).roundToInt()
        val offsetDb: Float

        init {
            val w1 = tan(PI * lo / rate)
            val w2 = tan(PI * hi / rate)
            val wide = w2 - w1
            val middle = w1 * w2
            // the pole of the low pass, and the two it turns into: p = wide * pole / 2 +- sqrt((wide * pole / 2)^2 - middle)
            val pr = -wide * sqrt(0.5) / 2
            val pi = wide * sqrt(0.5) / 2
            val sr = pr * pr - pi * pi - middle
            val si = 2 * pr * pi
            val m = hypot(sr, si)
            val rr = sqrt((m + sr) / 2)
            val ri = sqrt((m - sr) / 2) * (if (si < 0) -1 else 1)
            for (k in 0..1) {
                val re = if (k == 0) pr + rr else pr - rr
                val im = if (k == 0) pi + ri else pi - ri
                // (1 + s) / (1 - s)
                val d = (1 - re) * (1 - re) + im * im
                val zr = (1 - re * re - im * im) / d
                val zi = 2 * im / d
                a1[k] = -2 * zr
                a2[k] = zr * zr + zi * zi
            }
            gain = 1 / loudnessAt(2 * atan(sqrt(middle)))
            val hz = sqrt(lo * hi)
            offsetDb = (EVEN_DB - MeterScale.USUAL_DB + (TILT_DB * log2(hz / 200)).coerceAtMost(TILT_MOST_DB)).toFloat()
        }

        /** the links without [gain] at the angle [w] */
        private fun loudnessAt(w: Double): Double {
            var out = 1.0
            for (k in 0..1) {
                val c = cos(w); val s = sin(w)
                val c2 = cos(2 * w); val s2 = sin(2 * w)
                out *= hypot(1 - c2, s2) / hypot(1 + a1[k] * c + a2[k] * c2, -a1[k] * s - a2[k] * s2)
            }
            return out
        }

        fun power(x: DoubleArray, y: DoubleArray): Double {
            link(0, x, y, gain)
            link(1, y, y, 1.0)
            var sum = 0.0
            for (v in y) sum += v * v
            return sum / y.size
        }

        private fun link(k: Int, from: DoubleArray, into: DoubleArray, by: Double) {
            val a1 = a1[k]; val a2 = a2[k]
            var z1 = z[k * 2]; var z2 = z[k * 2 + 1]
            for (i in from.indices) {
                val v = from[i] * by
                val o = v + z1
                z1 = z2 - a1 * o
                z2 = -v - a2 * o
                into[i] = o
            }
            // the tail of a sound gets smaller and smaller and slower and slower to count
            z[k * 2] = if (abs(z1) < TINY) 0.0 else z1
            z[k * 2 + 1] = if (abs(z2) < TINY) 0.0 else z2
        }
    }

    companion object {
        const val HOPS_S = 100
        private val UP = 1 - exp(-1.0 / (HOPS_S * 0.012))
        private val DOWN = 1 - exp(-1.0 / (HOPS_S * 0.050))
        private const val TINY = 1e-15
        /** seconds by hertz: a narrow band of eighteen hertz needs 25 ms */
        private const val ANSWER = 0.45
        /** a noise as loud in every band is 12 dB quieter in one of them, the usual song stands eleven over the lowest segment */
        private const val EVEN_DB = 12 + 11
        /** music has less of the high sounds: the same slope for all songs */
        private const val TILT_DB = 0.64
        private const val TILT_MOST_DB = 2.5

        private fun edges(rate: Int): DoubleArray {
            val top = minOf(16_000.0, rate * 0.45)
            return DoubleArray(MeterScale.BANDS + 1) { 40 * (top / 40).pow(it.toDouble() / MeterScale.BANDS) }
        }
    }
}
