package app.smradio.playback

/**
 * How far the listener is behind the live broadcast.
 *
 * A paused radio stream keeps downloading into the buffer, so after a resume the sound comes from the past. The delay
 * is the time spent paused since the stream was last opened, but never more than what the buffer actually holds
 * (when the server drops a connection nobody reads, the player runs dry and reconnects at the live edge).
 * Opening a stream again always brings the delay back to zero.
 *
 * Times are monotonic milliseconds passed in by the caller, so the class has no clock of its own.
 */
class LiveDelay {
    private var accumulatedMs = 0L
    private var pausedSince: Long? = null

    fun onPause(now: Long) {
        if (pausedSince == null) pausedSince = now
    }

    fun onResume(now: Long) {
        pausedSince?.let { accumulatedMs += (now - it).coerceAtLeast(0L) }
        pausedSince = null
    }

    /** The stream was (re)opened: whatever arrives next is the live edge. [playing] = play was requested. */
    fun onLive(now: Long, playing: Boolean) {
        accumulatedMs = 0L
        pausedSince = if (playing) null else now
    }

    fun behindMs(now: Long, bufferedMs: Long): Long {
        val paused = pausedSince?.let { (now - it).coerceAtLeast(0L) } ?: 0L
        return minOf(accumulatedMs + paused, bufferedMs.coerceAtLeast(0L))
    }

    companion object {
        /** Smaller delays are not worth mentioning (stalls, start-up cushion). */
        const val SLACK_SEC = 5

        fun isBehind(behindSec: Int): Boolean = behindSec >= SLACK_SEC

        /** "−2:15" */
        fun label(behindSec: Int): String =
            "−${behindSec / 60}:${(behindSec % 60).toString().padStart(2, '0')}"
    }
}
