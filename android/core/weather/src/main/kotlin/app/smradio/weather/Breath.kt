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
 * Hearing a breath on the microphone. A breath is a loud rush of air: noise, not tones. Blown straight into the
 * microphone it mostly rumbles low (wind noise below ~400 Hz, still noisy there), from further away it is broadband
 * hiss with a "flat" spectrum (spectral flatness: geometric over arithmetic mean of the power). A voice, a tone or
 * music has peaks (low flatness), and music from the phone's own small speaker has little bass.
 * Plain Kotlin over 16-bit PCM frames of [FRAME] samples at [RATE] Hz.
 */
object BreathSignal {
    const val RATE = 16_000
    const val FRAME = 512
    /** quieter than this (dB of full scale) is not a breath */
    const val MIN_DB = -36f
    const val MIN_FLATNESS = 0.2f
    const val MIN_LOW_SHARE = 0.6f
    const val MIN_LOW_FLATNESS = 0.04f

    fun db(pcm: ShortArray): Float {
        var sum = 0.0
        for (s in pcm) sum += s.toDouble() * s
        val rms = sqrt(sum / pcm.size) / 32768.0
        return if (rms <= 1e-9) -120f else (20 * log10(rms)).toFloat()
    }

    /** [flatness] 100 Hz–4 kHz; [lowShare] of the power 30–400 Hz in 30 Hz–4 kHz; [lowFlatness] 30–400 Hz */
    class Measure(val db: Float, val flatness: Float, val lowShare: Float, val lowFlatness: Float) {
        val breath get() = db > MIN_DB && ((lowShare > MIN_LOW_SHARE && lowFlatness > MIN_LOW_FLATNESS) || flatness > MIN_FLATNESS)
    }

    fun measure(pcm: ShortArray): Measure {
        val n = FRAME
        val re = DoubleArray(n) { i -> if (i < pcm.size) pcm[i] * (0.5 - 0.5 * cos(2 * PI * i / (n - 1))) else 0.0 }
        val im = DoubleArray(n)
        fft(re, im)
        val p = DoubleArray(n / 2 + 1) { re[it] * re[it] + im[it] * im[it] + 1e-9 }
        fun bin(hz: Int) = (hz.toDouble() * n / RATE).let { kotlin.math.ceil(it).toInt() }
        fun flat(from: Int, to: Int): Double {
            var logSum = 0.0; var sum = 0.0
            for (k in from..to) { logSum += ln(p[k]); sum += p[k] }
            val c = to - from + 1
            return exp(logSum / c) / (sum / c)
        }
        fun sum(from: Int, to: Int) = (from..to).sumOf { p[it] }
        val lo = bin(30); val mid = 400 * n / RATE; val hi = 4000 * n / RATE
        return Measure(
            db(pcm), flat(bin(100), hi).toFloat(),
            (sum(lo, mid) / sum(lo, hi)).toFloat(), flat(lo, mid).toFloat(),
        )
    }

    fun flatness(pcm: ShortArray) = measure(pcm).flatness

    fun isBreath(pcm: ShortArray) = measure(pcm).breath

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

/** Listens for a breath for [ms]: each frame says whether it is one (the microphone in the app, a fake in tests). */
fun interface BreathListener {
    suspend fun listen(ms: Long, onFrame: (Boolean) -> Unit)
}
