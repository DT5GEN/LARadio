package app.smradio.lyrics

import kotlin.math.abs
import kotlin.math.max

/**
 * Smooths the position in the song for the lyrics. The radio estimate jumps by a second or so (audio arrives in
 * network bursts while the player's buffer size is read once a second), which made the lit line hop back and
 * forth. While playing, this clock runs on its own and never goes backwards, catching up small differences a
 * few percent per update; a difference over [jumpMs] (a new song, a seek, a reconnect) is taken at once.
 */
class SmoothClock(private val jumpMs: Long = 2_000, private val catchUp: Double = 0.06) {
    private var last: Long? = null
    private var lastAt = 0L

    fun update(raw: Long?, nowMs: Long, playing: Boolean): Long? {
        if (raw == null) {
            last = null
            return null
        }
        val prev = last
        val out = if (prev == null) raw else {
            val predicted = if (playing) prev + (nowMs - lastAt) else prev
            val diff = raw - predicted
            when {
                abs(diff) > jumpMs -> raw
                !playing -> predicted
                else -> max(prev, predicted + (diff * catchUp).toLong())
            }
        }
        last = out
        lastAt = nowMs
        return out
    }
}
