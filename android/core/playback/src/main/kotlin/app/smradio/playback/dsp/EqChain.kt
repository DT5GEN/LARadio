package app.smradio.playback.dsp

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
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
 * switch changes the colour of the sound, not its volume. Where a loud station leaves no room, less is added ([share]):
 * the raised bass gives way, not the voice beside it. Only what is over the ceiling even then lowers the whole sound.
 * Next to nothing is left to the soft clipper: a bent bass made the voice over it hoarse (D-202). Both wait longer than the time between
 * two beats before they let go: a quick limiter let the bass "pump" the music.
 */
class EqChain(private val channels: Int, private val sampleRate: Int) {
    private val filters = Array(EQ_BANDS.size) { Biquad(channels) }
    private val release = 1.0 - kotlin.math.exp(-1.0 / (RELEASE_S * sampleRate))
    private val hold = (HOLD_S * sampleRate).toInt()
    private val dry = DoubleArray(channels)
    private val cuts = BooleanArray(EQ_BANDS.size)

    /** how much of what the raised bands add is in the sound, 1: all of it */
    private var share = 1.0
    private var shareHeld = 0
    /** the whole level on top of it */
    private var limiter = 1.0
    private var limiterHeld = 0
    /** the loudest the filters make a tone, times */
    private var most = 1.0
    private var level = 1.0

    /** no fader is moved: the sound passes as it is */
    var flat = true
        private set

    /** the level moved back, dB */
    var trimDb = 0.0
        private set

    /** what is held back now from the tone that is raised most, dB (0 or less) */
    val limiterDb: Double get() = 20 * log10(limiter * (1 + (most - 1) * share) / most)

    /** the last frame had no room: something had to be held back anew */
    var full = false
        private set

    fun set(gains: FloatArray) {
        filters.forEachIndexed { i, f -> f.configure(EQ_BANDS[i], gains.getOrElse(i) { 0f }.toDouble(), sampleRate) }
        for (i in cuts.indices) cuts[i] = gains.getOrElse(i) { 0f } < 0f
        flat = gains.all { abs(it) < 0.01f }
        trimDb = if (flat) 0.0 else -louderBy().coerceIn(-MOST_TRIM_DB, MOST_TRIM_DB)
        level = 10.0.pow(trimDb / 20)
        most = max(1.0, 10.0.pow(tones().maxOf { gainDbAt(it) } / 20))
    }

    /** How much louder music gets to the ear: its power in each third of an octave, with the bass counted as it is heard. */
    private fun louderBy(): Double {
        var before = 0.0
        var after = 0.0
        for (hz in tones()) {
            val weight = minOf(1.0, (hz / 200.0).pow(1.5)) * minOf(1.0, 4_000.0 / hz)
            before += weight
            after += weight * 10.0.pow(gainDbAt(hz) / 10)
        }
        return 10 * log10(after / before)
    }

    /** Every third of an octave of what is heard. */
    private fun tones() = generateSequence(63.0) { it * THIRD }.takeWhile { it < minOf(12_000.0, sampleRate * 0.45) }

    private fun gainDbAt(hz: Double) = filters.sumOf { it.gainDbAt(hz, sampleRate) }

    fun process(frame: DoubleArray) {
        full = false
        if (flat) return
        // the largest share with which every channel still fits
        var fits = 1.0
        var near = false
        for (ch in 0 until channels) {
            var x = frame[ch] * level
            // what is taken away is taken away whole; only what is added can be less
            for (i in filters.indices) if (cuts[i]) x = filters[i].process(x, ch)
            var y = x
            for (i in filters.indices) if (!cuts[i]) y = filters[i].process(y, ch)
            val change = y - x
            dry[ch] = x
            frame[ch] = change
            val now = x + change * share
            if (abs(now) > CEILING * NEAR) near = true
            if (abs(now) > CEILING) {
                val room = (if (now > 0) CEILING - x else CEILING + x) / abs(change)
                // when the change itself takes the peak down, less of it would not help
                if (now * change > 0) fits = min(fits, room)
            }
        }
        if (fits < share) { share = max(fits, LEAST_SHARE); shareHeld = hold; full = true }
        else if (near) shareHeld = hold
        else if (shareHeld > 0) shareHeld--
        else share += (1.0 - share) * release

        var peak = 0.0
        for (ch in 0 until channels) { frame[ch] = dry[ch] + frame[ch] * share; peak = max(peak, abs(frame[ch])) }
        if (peak * limiter > CEILING) { limiter = CEILING / peak; limiterHeld = hold; full = true }
        else if (peak * limiter > CEILING * NEAR) limiterHeld = hold
        else if (limiterHeld > 0) limiterHeld--
        else limiter += (1.0 - limiter) * release
        for (ch in 0 until channels) frame[ch] = softClip(frame[ch] * limiter)
    }

    fun reset() {
        filters.forEach { it.reset() }
        share = 1.0
        shareHeld = 0
        limiter = 1.0
        limiterHeld = 0
    }

    /** Straight up to [KNEE], then bent so that nothing passes 1: only the very tips, which is not heard. */
    private fun softClip(x: Double): Double {
        val a = abs(x)
        return if (a <= KNEE) x else sign(x) * (KNEE + (1.0 - KNEE) * tanh((a - KNEE) / (1.0 - KNEE)))
    }

    private companion object {
        const val CEILING = 1.02
        const val KNEE = 0.9
        /** below it the whole level gives way: the equalizer stays an equalizer */
        const val LEAST_SHARE = 0.25
        const val NEAR = 0.9
        const val HOLD_S = 0.6
        const val RELEASE_S = 2.0
        const val MOST_TRIM_DB = 9.0
        val THIRD = 2.0.pow(1.0 / 3)
    }
}
