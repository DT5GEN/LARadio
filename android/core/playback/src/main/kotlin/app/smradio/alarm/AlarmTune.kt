package app.smradio.alarm

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * The tune of the alarm, made by the app: the time signal of an old receiver, five short beeps and a long one, then a
 * slow chime over it. No file and no network, so it cannot fail; it goes round without a seam.
 */
object AlarmTune {
    const val RATE = 22_050
    const val SECONDS = 15

    /** start in seconds, tone in hertz */
    private val CHIME = listOf(
        6.5 to 523.25, 6.9 to 659.25, 7.3 to 783.99, 7.7 to 1046.5, 8.5 to 783.99, 8.9 to 659.25,
        9.7 to 587.33, 10.1 to 698.46, 10.5 to 880.0, 10.9 to 1174.66, 11.7 to 783.99, 12.1 to 987.77, 12.5 to 1046.5,
    )

    fun samples(): ShortArray {
        val sum = FloatArray(RATE * SECONDS)
        for (i in 0..5) beep(sum, i.toDouble(), if (i < 5) 0.12 else 0.5)
        for ((at, hz) in CHIME) bell(sum, at, hz)
        return ShortArray(sum.size) { (sum[it].coerceIn(-1f, 1f) * 32_000).toInt().toShort() }
    }

    private fun beep(sum: FloatArray, at: Double, long: Double) {
        val from = (at * RATE).toInt()
        val n = (long * RATE).toInt()
        val edge = RATE / 200f
        for (i in 0 until n) {
            val soft = minOf(i / edge, (n - i) / edge, 1f)
            sum[from + i] += (0.55 * sin(2 * PI * 1_000 * i / RATE)).toFloat() * soft
        }
    }

    /** a struck string: overtones that die out sooner than the tone itself */
    private fun bell(sum: FloatArray, at: Double, hz: Double) {
        val from = (at * RATE).toInt()
        for (i in 0 until minOf((2.4 * RATE).toInt(), sum.size - from)) {
            val t = i.toDouble() / RATE
            val rise = minOf(t / 0.008, 1.0)
            var v = 0.0
            for (k in 1..4) v += sin(2 * PI * hz * k * t) * exp(-t * (1.6 + k)) / (k * k)
            sum[from + i] += (0.42 * rise * v).toFloat()
        }
    }
}
