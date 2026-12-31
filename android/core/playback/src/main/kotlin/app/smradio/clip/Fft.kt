package app.smradio.clip

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** How much of every frequency there is in a window of [size] samples (a power of two), with a Hann window. */
class Fft(private val size: Int) {
    private val window = DoubleArray(size) { 0.5 - 0.5 * cos(2 * PI * it / size) }
    private val wr = DoubleArray(size / 2) { cos(-2 * PI * it / size) }
    private val wi = DoubleArray(size / 2) { sin(-2 * PI * it / size) }
    private val re = DoubleArray(size)
    private val im = DoubleArray(size)

    /** Fills [into] with size / 2 magnitudes; a full sine gives about 1 in its place. */
    fun magnitudes(sample: (Int) -> Float, into: FloatArray) {
        for (i in 0 until size) { re[i] = sample(i) * window[i]; im[i] = 0.0 }
        var j = 0
        for (i in 1 until size) {
            var bit = size shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { val t = re[i]; re[i] = re[j]; re[j] = t }
        }
        var len = 2
        while (len <= size) {
            val half = len / 2
            val step = size / len
            for (i in 0 until size step len) for (k in 0 until half) {
                val a = i + k
                val b = a + half
                val vr = re[b] * wr[k * step] - im[b] * wi[k * step]
                val vi = re[b] * wi[k * step] + im[b] * wr[k * step]
                re[b] = re[a] - vr; im[b] = im[a] - vi
                re[a] += vr; im[a] += vi
            }
            len = len shl 1
        }
        for (i in into.indices) into[i] = (sqrt(re[i] * re[i] + im[i] * im[i]) * 4 / size).toFloat()
    }
}
