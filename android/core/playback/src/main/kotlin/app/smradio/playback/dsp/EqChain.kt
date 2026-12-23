package app.smradio.playback.dsp

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.tanh

/** The ready sounds of the equalizer screen; also in design/tokens.json (eq.presets). */
enum class EqPreset(val gains: List<Float>) {
    FLAT(listOf(0f, 0f, 0f, 0f, 0f)),
    LESS_BASS(listOf(-9f, -4f, 0f, 0f, 0f)),
    MORE_BASS(listOf(9f, 4f, 0f, 0f, 0f)),

    /** over the noise of the road, which hides the bass and the consonants; less of the boom of a car */
    CAR(listOf(4f, -2f, 1f, 5f, 6f)),
    VOICE(listOf(-9f, -3f, 4f, 6f, 0f)),
    TREBLE(listOf(0f, 0f, 0f, 4f, 9f)),
}

/**
 * The equalizer for sound frame by frame (samples of -1..1); plain Kotlin, measured on noise in the tests (D-199).
 *
 * Raising a band makes the whole louder, so the level is moved back by what the ear would notice ([trimDb]): the
 * switch changes the colour of the sound, not its volume. What still goes over the ceiling is held by a limiter that
 * waits longer than the time between two beats before it lets go: a quick one let the bass "pump" the music. The
 * last two decibels are left to a soft clipper.
 */
class EqChain(private val channels: Int, private val sampleRate: Int) {
    private val filters = Array(EQ_BANDS.size) { Biquad(channels) }
    private val release = 1.0 - kotlin.math.exp(-1.0 / (RELEASE_S * sampleRate))
    private val hold = (HOLD_S * sampleRate).toInt()
    private var held = 0
    private var limiter = 1.0
    private var level = 1.0

    /** no fader is moved: the sound passes as it is */
    var flat = true
        private set

    /** the level moved back, dB */
    var trimDb = 0.0
        private set

    /** what the limiter takes now, dB (0 or less) */
    val limiterDb: Double get() = 20 * log10(limiter)

    fun set(gains: FloatArray) {
        filters.forEachIndexed { i, f -> f.configure(EQ_BANDS[i], gains.getOrElse(i) { 0f }.toDouble(), sampleRate) }
        flat = gains.all { abs(it) < 0.01f }
        trimDb = if (flat) 0.0 else -louderBy().coerceIn(-MOST_TRIM_DB, MOST_TRIM_DB)
        level = 10.0.pow(trimDb / 20)
    }

    /** How much louder music gets to the ear: its power in each third of an octave, with the bass counted as it is heard. */
    private fun louderBy(): Double {
        var before = 0.0
        var after = 0.0
        var hz = 63.0
        while (hz < minOf(12_000.0, sampleRate * 0.45)) {
            val weight = minOf(1.0, (hz / 200.0).pow(1.5)) * minOf(1.0, 4_000.0 / hz)
            before += weight
            after += weight * 10.0.pow(filters.sumOf { it.gainDbAt(hz, sampleRate) } / 10)
            hz *= THIRD
        }
        return 10 * log10(after / before)
    }

    fun process(frame: DoubleArray) {
        if (flat) return
        var peak = 0.0
        for (ch in 0 until channels) {
            var x = frame[ch] * level
            for (f in filters) x = f.process(x, ch)
            frame[ch] = x
            peak = max(peak, abs(x))
        }
        val target = if (peak > CEILING) CEILING / peak else 1.0
        when {
            target < limiter -> { limiter = target; held = hold }
            // the next beat is about as loud: wait for it
            peak * limiter > CEILING * NEAR -> held = hold
            held > 0 -> held--
            else -> limiter += (target - limiter) * release
        }
        for (ch in 0 until channels) frame[ch] = softClip(frame[ch] * limiter)
    }

    fun reset() {
        filters.forEach { it.reset() }
        limiter = 1.0
        held = 0
    }

    /** Straight up to [KNEE], then bent so that nothing passes 1. */
    private fun softClip(x: Double): Double {
        val a = abs(x)
        return if (a <= KNEE) x else sign(x) * (KNEE + (1.0 - KNEE) * tanh((a - KNEE) / (1.0 - KNEE)))
    }

    private companion object {
        /** the soft clipper takes what is between the knee and here */
        const val CEILING = 1.3
        const val KNEE = 0.8
        const val NEAR = 0.9
        const val HOLD_S = 0.6
        const val RELEASE_S = 2.0
        const val MOST_TRIM_DB = 9.0
        val THIRD = 2.0.pow(1.0 / 3)
    }
}
