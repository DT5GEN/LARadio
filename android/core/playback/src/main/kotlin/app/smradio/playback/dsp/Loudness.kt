package app.smradio.playback.dsp

import kotlin.math.log10
import kotlin.math.pow

/**
 * Stations are not equally loud: this finds how loud the one that plays is and brings the bars closer to the usual, all the
 * bands by the same. It listens before the equalizer, or it would undo it.
 */
class Loudness(rate: Int) {
    private val block = (rate / 10).coerceAtLeast(1)
    private var sum = 0.0
    private var n = 0
    private var mean = 0.0
    private var weight = 0.0

    var gainDb = 0f
        private set

    fun reset() { sum = 0.0; n = 0; mean = 0.0; weight = 0.0; gainDb = 0f }

    fun add(x: Double) {
        sum += x * x
        if (++n < block) return
        val power = sum / block
        sum = 0.0
        n = 0
        if (power < SILENCE) return
        // a quiet place of a song says little about the station
        val counts = if (power < mean * QUIET) QUIET_COUNTS else 1.0
        // at the start every block counts a lot, later the last seconds do
        weight = (weight + counts).coerceAtMost(BLOCKS)
        mean += (power - mean) * counts / weight
        gainDb = (MeterScale.USUAL_DB - 10 * log10(mean)).toFloat().coerceIn(-MOST_DB, MOST_DB)
    }

    private companion object {
        const val MOST_DB = 6f
        /** 17 seconds */
        const val BLOCKS = 170.0
        const val QUIET_COUNTS = 0.1
        val QUIET = 10.0.pow(-1.0)
        val SILENCE = 10.0.pow(-6.5)
    }
}
