package app.smradio.playback

/**
 * Tells a stutter from a single gap in the sound: [FREQUENT] gaps within [WINDOW_MS] are one. While it goes on it is
 * reported once in [REPORT_MS], with the number of gaps since the last report.
 */
class UnderrunWatch {
    private val recent = ArrayDeque<Long>()
    private var sinceReport = 0
    private var reportedAt: Long? = null

    /** A gap at [nowMs]; the number of gaps when it is time to report a stutter, otherwise null. */
    fun onUnderrun(nowMs: Long): Int? {
        recent.addLast(nowMs)
        while (nowMs - recent.first() > WINDOW_MS) recent.removeFirst()
        sinceReport++
        if (recent.size < FREQUENT) {
            // single gaps far from each other do not add up
            sinceReport = recent.size
            return null
        }
        if (reportedAt?.let { nowMs - it < REPORT_MS } == true) return null
        reportedAt = nowMs
        return sinceReport.also { sinceReport = 0 }
    }

    /** Something else plays now. */
    fun reset() {
        recent.clear()
        sinceReport = 0
        reportedAt = null
    }

    private companion object {
        const val WINDOW_MS = 30_000L
        const val FREQUENT = 3
        const val REPORT_MS = 60_000L
    }
}
