package app.smradio.clip

import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Where what was played is heard in the microphone (D-251): its sample n is the sample n - [delay] - [pace] * n of the
 * player. The player and the microphone count by crystals of their own, and a difference of a few millionths is enough
 * to spoil everything.
 */
class Paced(val delay: Double, val pace: Double, /** windows in which the song was found, and all that were looked at */ val used: Int, val of: Int, /** the song was long enough for the pace */ val sure: Boolean)

object SongPace {
    /** [guess]: the delay by the clocks of Android. Null: the song is not heard there. [on] false: enough. */
    fun find(played: ShortBuffer, said: ShortBuffer, rate: Int, guess: Double, on: () -> Boolean): Paced? {
        val size = said.limit()
        // of a very short one there are more pieces when they are smaller
        val win = if (size < rate * ENOUGH_S) rate else rate * 2
        if (size < win || played.limit() < win) return null
        // a long one is looked at in so many places as are enough
        val step = max(if (size < win * 4) rate / 4 else rate, (size - win) / MOST)
        val n = Integer.highestOneBit(win + rate / 2 - 1) * 2
        val waves = Waves(n)
        val f = n / 2 + 1
        val ar = DoubleArray(f); val ai = DoubleArray(f); val br = DoubleArray(f); val bi = DoubleArray(f)
        val x = DoubleArray(n)
        val bite = ShortArray(win)
        val soft = DoubleArray(win) { 0.5 - 0.5 * cos(2 * PI * it / win) }
        val low = (300L * n / rate).toInt()
        val high = (12_000L * n / rate).toInt()
        val far = rate / 5
        val shift = Math.round(guess).toInt()
        val at = ArrayList<Double>()
        val by = ArrayList<Double>()
        var looked = 0

        fun window(from: ShortBuffer, start: Int, re: DoubleArray, im: DoubleArray): Double {
            from.some(start, bite, win)
            var sum = 0.0
            for (i in 0 until win) { val s = bite[i] / 32768.0; sum += s * s; x[i] = s * soft[i] }
            x.fill(0.0, win, n)
            waves.forward(x, re, im)
            return sqrt(sum / win)
        }

        for (start in 0..size - win step step) {
            if (!on()) return null
            if (window(played, start - shift, ar, ai) < QUIET || window(said, start, br, bi) < SILENT) continue
            looked++
            var top = 0.0
            for (k in low..high) {
                val r = br[k] * ar[k] + bi[k] * ai[k]
                val i = bi[k] * ar[k] - br[k] * ai[k]
                ar[k] = r; ai[k] = i
                top = max(top, r * r + i * i)
            }
            // only where a frequency came, not how loud it is: the sharpest mark there is
            val floor = 1e-9 * sqrt(top)
            for (k in 0 until f) if (k < low || k > high) { ar[k] = 0.0; ai[k] = 0.0 } else { val m = sqrt(ar[k] * ar[k] + ai[k] * ai[k]) + floor; ar[k] /= m; ai[k] /= m }
            waves.inverse(ar, ai, x)
            fun c(lag: Int) = x[(lag + n) % n]
            var best = 0
            var sum = 0.0
            for (lag in -far..far) { val v = c(lag); sum += v * v; if (v > c(best)) best = lag }
            if (c(best) < CLEAR * sqrt(sum / (2 * far + 1))) continue
            fun between(place: Double): Double { var v = 0.0; val a = floor(place).toInt(); for (k in a - 15..a + 16) { val d = place - k; v += c(k) * sinc(d) * (0.5 + 0.5 * cos(PI * d / 17)) }; return v }
            var fine = best.toDouble()
            var most = c(best)
            for (q in -FINE..FINE) { val v = between(best + q.toDouble() / FINE); if (v > most) { most = v; fine = best + q.toDouble() / FINE } }
            at += start + win / 2.0
            by += shift + fine
        }
        if (at.size < 2 || at.size < looked * PART) return null
        val gap = max(1, (4 * rate / step.toDouble()).toInt())
        fun slope(some: List<Int>): Double? = ArrayList<Double>().apply {
            for (i in some) for (j in some) if (j >= i + gap) add((by[j] - by[i]) / (at[j] - at[i]))
        }.takeIf { it.size >= FEW }?.median()
        fun middle(some: List<Int>, pace: Double) = some.map { by[it] - pace * at[it] }.median()
        var good = at.indices.toList()
        var pace = slope(good) ?: 0.0
        val line = middle(good, pace)
        good = good.filter { abs(by[it] - pace * at[it] - line) < NEAR }
        val again = slope(good)
        pace = (again ?: 0.0).coerceIn(-WILD, WILD)
        if (good.size < 2 || good.size < looked * PART) return null
        return Paced(middle(good, pace), pace, good.size, looked, again != null)
    }

    private fun List<Double>.median(): Double = sorted().let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }

    /** seconds, with the silence before the song: a song that is not found in that is not there */
    const val ENOUGH_S = 3
    private const val MOST = 120
    private const val QUIET = 0.002
    private const val SILENT = 0.00005
    /** so many times over the noise of the mark */
    private const val CLEAR = 8.0
    private const val PART = 0.25
    private const val FINE = 16
    private const val FEW = 6
    /** samples beside the line: another way through the room was louder there */
    private const val NEAR = 12.0
    /** no crystal is that wrong */
    private const val WILD = 5e-4
}

internal fun sinc(d: Double) = if (abs(d) < 1e-9) 1.0 else sin(PI * d) / (PI * d)

/** [count] samples from [start] on; outside there is silence. */
internal fun ShortBuffer.some(start: Int, into: ShortArray, count: Int) {
    val from = start.coerceIn(0, limit())
    val to = (start + count).coerceIn(from, limit())
    into.fill(0, 0, (from - start).coerceIn(0, count))
    if (to > from) take(from, into, from - start, to - from)
    into.fill(0, (to - start).coerceIn(0, count), count)
}

/** What was played, counted by the clock of the microphone, [early] samples before it is heard. The curve through the samples, not straight lines: those would take the highs away. */
internal class Followed(private val played: ShortBuffer, private val paced: Paced, private val early: Int) {
    private val bite = ShortArray(BLOCK + TAPS + 8)

    fun read(start: Int, into: DoubleArray, at: Int, count: Int) {
        require(count <= BLOCK)
        fun place(n: Int) = n - paced.delay - paced.pace * n + early
        val first = floor(place(start)).toInt() - TAPS / 2 + 1
        played.some(first, bite, bite.size)
        for (i in 0 until count) {
            val p = place(start + i)
            val a = floor(p).toInt()
            val fine = (p - a) * PHASES
            val q = fine.toInt()
            val part = fine - q
            val from = a - TAPS / 2 + 1 - first
            var v = 0.0
            for (k in 0 until TAPS) v += bite[from + k] * (TABLE[q * TAPS + k] * (1 - part) + TABLE[(q + 1) * TAPS + k] * part)
            into[at + i] = v / 32768.0
        }
    }

    companion object {
        const val BLOCK = 1_024
        private const val TAPS = 32
        private const val PHASES = 256
        private val TABLE = DoubleArray((PHASES + 1) * TAPS) { val d = it / TAPS / PHASES.toDouble() - (it % TAPS - TAPS / 2 + 1); sinc(d) * (0.42 + 0.5 * cos(PI * d / (TAPS / 2)) + 0.08 * cos(2 * PI * d / (TAPS / 2))) }
    }
}
