package app.smradio.clip

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

/** How much of every frequency there is in a window of [size] samples (a power of two), with a Hann window. */
class Fft(private val size: Int) {
    private val window = DoubleArray(size) { 0.5 - 0.5 * cos(2 * PI * it / size) }
    private val waves = Waves(size)
    private val x = DoubleArray(size)
    private val re = DoubleArray(size / 2 + 1)
    private val im = DoubleArray(size / 2 + 1)

    /** Fills [into] with size / 2 magnitudes; a full sine gives about 1 in its place. */
    fun magnitudes(sample: (Int) -> Float, into: FloatArray) {
        for (i in 0 until size) x[i] = sample(i) * window[i]
        waves.forward(x, re, im)
        for (i in into.indices) into[i] = (sqrt(re[i] * re[i] + im[i] * im[i]) * 4 / size).toFloat()
    }
}
