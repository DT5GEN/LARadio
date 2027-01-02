package app.smradio.playback.dsp

/** What is heard now: the sink tells the place of the sound every few milliseconds, between two of them the clock goes on by itself. */
class SoundClock {
    private class Mark(val us: Long, val atNs: Long, val goes: Boolean)

    @Volatile private var mark: Mark? = null
    private var goes = false

    fun at(us: Long, nowNs: Long) { mark = Mark(us, nowNs, goes) }

    fun playing(on: Boolean, nowNs: Long) {
        val us = nowUs(nowNs)
        goes = on
        if (us != null) at(us, nowNs)
    }

    fun clear() { mark = null }

    /** null: nothing is played */
    fun nowUs(nowNs: Long): Long? = mark?.let { if (it.goes) it.us + ((nowNs - it.atNs) / 1000).coerceIn(0, MOST_US) else it.us }

    companion object {
        /** without news from the sink for so long the sound is stuck */
        const val MOST_US = 100_000L
    }
}
