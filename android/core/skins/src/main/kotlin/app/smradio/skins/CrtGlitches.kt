package app.smradio.skins

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * When the old monitor is disturbed: a band of interference rolls down the screen, and in "hardcore" ([hard]) the
 * picture now and then loses its vertical sync and jumps. Each is switched by itself; switched off, it is gone at the
 * next [step] and starts its waiting anew when it is switched on. Time in nanoseconds.
 */
class CrtGlitches(private val hard: Boolean, startNs: Long, private val random: Random = Random) {
    /** strength of the band, 0..1, and how far down the screen it is, 0..1 */
    var band = 0f
        private set
    var bandAt = 0f
        private set

    /** how far the picture has jumped, dp */
    var roll = 0f
        private set

    private var nextBand = startNs + bandGap()
    private var bandStart = NONE
    private var nextRoll = startNs + rollGap()
    private var rollStart = NONE
    private var rollBy = 0f

    /** how long to wait for the next frame: twice as often while something moves */
    val stepMs: Long get() = if (bandStart != NONE || rollStart != NONE) 33L else 66L

    private fun gap(fromMs: Long, extraMs: Long) = (fromMs + random.nextLong(extraMs)) * 1_000_000L
    private fun bandGap() = if (hard) gap(8_000, 6_000) else gap(15_000, 5_000)
    private fun rollGap() = gap(20_000, 25_000)

    fun step(now: Long, bandOn: Boolean, jumpsOn: Boolean) {
        if (bandOn) moveBand(now) else { band = 0f; bandStart = NONE; nextBand = maxOf(nextBand, now + BAND_AFTER_ON_NS) }
        if (hard && jumpsOn) moveRoll(now) else { roll = 0f; rollStart = NONE; nextRoll = maxOf(nextRoll, now + BAND_AFTER_ON_NS) }
    }

    private fun moveBand(now: Long) {
        if (bandStart == NONE) { if (now < nextBand) return; bandStart = now }
        val p = (now - bandStart) / 1e9f / BAND_S
        if (p >= 1f) { band = 0f; bandStart = NONE; nextBand = now + bandGap() }
        else { band = sin(p * PI).toFloat(); bandAt = p }
    }

    private fun moveRoll(now: Long) {
        if (rollStart == NONE) {
            if (now < nextRoll) return
            rollStart = now
            rollBy = (if (random.nextBoolean()) 1f else -1f) * (15f + random.nextFloat() * 25f)
        }
        val p = (now - rollStart) / 1e9f / ROLL_S
        if (p >= 1f) { roll = 0f; rollStart = NONE; nextRoll = now + rollGap() }
        else roll = rollBy * exp(-5f * p) * cos(14f * p)
    }

    private companion object {
        const val NONE = -1L
        const val BAND_S = 0.9f
        const val ROLL_S = 0.7f
        /** switched on, the disturbance shows itself soon, but not under the finger */
        const val BAND_AFTER_ON_NS = 3_000_000_000L
    }
}
