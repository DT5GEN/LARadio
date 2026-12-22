package app.smradio.playback

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Sound that got lost between the file and the speaker. The player tells of a jump only when 200 ms are missing, so
 * one jump is several frames lost one by one: that is heard as a stutter while no data is missing ([UnderrunWatch]
 * stays silent). The log gets one line a minute.
 */
class LostSound {
    data class Report(val jumps: Int, val ms: Long)

    private val recent = ArrayDeque<Long>()
    private var jumps = 0
    private var us = 0L
    private var reportedAt: Long? = null

    /** The jumps come one after another: [FREQUENT] within [WINDOW_MS]. */
    val series: Boolean get() = recent.size >= FREQUENT

    /** A jump of [lostUs] at [nowMs]; what to write when it is time to, otherwise null. */
    fun onJump(nowMs: Long, lostUs: Long): Report? {
        recent.addLast(nowMs)
        while (nowMs - recent.first() > WINDOW_MS) recent.removeFirst()
        jumps++
        us += abs(lostUs)
        if (reportedAt?.let { nowMs - it < REPORT_MS } == true) return null
        reportedAt = nowMs
        return take()
    }

    /** Something else plays now, or another decoder: what has not been said yet. */
    fun flush(): Report? {
        recent.clear()
        reportedAt = null
        return take()
    }

    private fun take(): Report? = if (jumps == 0) null else Report(jumps, us / 1000).also { jumps = 0; us = 0 }

    companion object {
        private const val WINDOW_MS = 30_000L
        private const val FREQUENT = 3
        private const val REPORT_MS = 60_000L

        /** How many frames of [mime] are [ms] of sound; null: unknown. */
        fun frames(ms: Long, mime: String?, sampleRate: Int): Int? {
            val samples = when (mime) {
                "audio/mpeg" -> if (sampleRate >= 32_000) 1152 else 576
                "audio/mp4a-latm" -> 1024
                else -> return null
            }
            return if (sampleRate <= 0) null else (ms / 1000.0 * sampleRate / samples).roundToInt()
        }
    }
}
