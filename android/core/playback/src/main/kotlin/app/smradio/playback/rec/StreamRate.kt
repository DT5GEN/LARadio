package app.smradio.playback.rec

import kotlin.math.abs
import kotlin.math.roundToInt

/** What is known of the stream that is received: its real codec (empty until the first bytes) and its bitrate (0: unknown). */
data class AirStream(val codec: String = "", val kbps: Int = 0)

/**
 * The bitrate the display shows (D-286): counted from the frames of the stream, else what the station says of itself, else
 * the catalogue. Never the speed of the network (D-162). Once shown, it changes only when another number holds.
 */
class StreamRate {
    /** 0: not known, nothing is shown */
    var kbps = 0
        private set
    private var fromBytes = 0L
    private var fromMs = 0L
    private var next = 0
    private var nextSince = 0L

    /** Another station or another stream. */
    fun reset() { kbps = 0; fromBytes = 0; fromMs = 0; next = 0 }

    /** The same station with other sound in it (a variant of HLS): counted from here, what is shown stays till then. */
    fun recount(bytes: Long, ms: Long) { fromBytes = bytes; fromMs = ms }

    /** [bytes], [ms]: of sound since the clock of the stream was reset; [header], [catalog]: kbit/s, 0 if not said. */
    fun update(now: Long, bytes: Long, ms: Long, header: Int, catalog: Int): Int {
        if (ms < fromMs || bytes < fromBytes) { fromBytes = 0; fromMs = 0 }
        val heard = ms - fromMs
        val found = if (heard >= ENOUGH_MS) rounded((bytes - fromBytes) * 8.0 / heard) else said(header) ?: said(catalog) ?: return kbps
        when {
            kbps == 0 -> kbps = found
            same(found, kbps) -> next = 0
            next == 0 || !same(found, next) -> { next = found; nextSince = now }
            now - nextSince >= HOLDS_MS -> { kbps = found; next = 0 }
        }
        return kbps
    }

    /** the average of a changing bitrate creeps by a unit or two: that is no news */
    private fun same(a: Int, b: Int) = a == b || a !in USUAL && b !in USUAL && abs(a - b) <= b * 0.05

    private fun said(kbps: Int): Int? = (if (kbps >= 8_000) kbps / 1_000 else kbps).takeIf { it in 8..640 }

    companion object {
        private val USUAL = intArrayOf(32, 48, 64, 96, 128, 160, 192, 256, 320)
        /** of sound: a few frames of a changing bitrate say little */
        private const val ENOUGH_MS = 4_000L
        private const val HOLDS_MS = 10_000L

        /** The usual value within a tenth, else the whole number. */
        fun rounded(kbps: Double): Int = USUAL.minBy { abs(it - kbps) }.takeIf { abs(it - kbps) <= it * 0.1 } ?: kbps.roundToInt()
    }
}
