package app.smradio.weather

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Hearing a breath on the microphone: a breath is a loud rush of air — broadband noise, so its spectrum is "flat"
 * (spectral flatness: geometric over arithmetic mean of the power), unlike a voice, a tone or music from the speaker.
 * Plain Kotlin over 16-bit PCM frames of [FRAME] samples at [RATE] Hz.
 */
object BreathSignal {
    const val RATE = 16_000
    const val FRAME = 512
    /** quieter than this (dB of full scale) is not a breath */
    const val MIN_DB = -36f
    const val MIN_FLATNESS = 0.2f

    fun db(pcm: ShortArray): Float {
        var sum = 0.0
        for (s in pcm) sum += s.toDouble() * s
        val rms = sqrt(sum / pcm.size) / 32768.0
        return if (rms <= 1e-9) -120f else (20 * log10(rms)).toFloat()
    }

    /** spectral flatness 0..1 between 100 Hz and 4 kHz (a Hann window, a plain radix-2 FFT) */
    fun flatness(pcm: ShortArray): Float {
        val n = FRAME
        val re = DoubleArray(n) { i -> if (i < pcm.size) pcm[i] * (0.5 - 0.5 * cos(2 * PI * i / (n - 1))) else 0.0 }
        val im = DoubleArray(n)
        fft(re, im)
        val lo = 100 * n / RATE
        val hi = 4000 * n / RATE
        var logSum = 0.0
        var sum = 0.0
        for (k in lo..hi) {
            val p = re[k] * re[k] + im[k] * im[k] + 1e-9
            logSum += ln(p)
            sum += p
        }
        val count = hi - lo + 1
        return (exp(logSum / count) / (sum / count)).toFloat()
    }

    fun isBreath(pcm: ShortArray) = db(pcm) > MIN_DB && flatness(pcm) > MIN_FLATNESS

    private fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            for (i in 0 until n step len) for (k in 0 until len / 2) {
                val wr = cos(ang * k); val wi = sin(ang * k)
                val ar = re[i + k + len / 2] * wr - im[i + k + len / 2] * wi
                val ai = re[i + k + len / 2] * wi + im[i + k + len / 2] * wr
                re[i + k + len / 2] = re[i + k] - ar; im[i + k + len / 2] = im[i + k] - ai
                re[i + k] += ar; im[i + k] += ai
            }
            len = len shl 1
        }
    }
}

/**
 * The fog of a breath at the bottom of the glass (where the microphone is): grows while you breathe — thicker and
 * wider — and dries up from the rim inward over [DRY_MS] once you stop. [radius] is a share of the screen width.
 */
class BreathFog {
    var level = 0f
        private set
    var radius = 0f
        private set
    val visible get() = level > 0.01f

    fun step(dtMs: Long, breathing: Boolean) {
        if (breathing) {
            level = min(1f, level + dtMs / 1500f)
            radius = min(0.55f, radius + dtMs / 4000f)
        } else if (level > 0f) {
            val before = level
            level = (level - dtMs / DRY_MS.toFloat()).coerceAtLeast(0f)
            // drying: the spot shrinks with its thickness
            radius = if (before > 0f) radius * (level / before).let { sqrt(it) } else 0f
            if (level <= 0.01f) { level = 0f; radius = 0f }
        }
    }

    companion object {
        const val DRY_MS = 8_000L
    }
}
