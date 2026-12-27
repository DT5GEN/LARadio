package app.smradio.skins

/**
 * Whose photos the header is to show (D-227): the country whose stations have sounded for [NEEDED_MS] together. Another
 * country starts the count anew; a pause or a reconnect only stops it, unless the silence is long. Times in ms of a
 * clock that never goes back.
 */
class CountryListening {
    private var country: String? = null
    private var heardMs = 0L
    private var lastAt = 0L
    private var soundAt: Long? = null

    /**
     * Called now and then while the player lives. [playing]: the country of the station that sounds at this moment, null
     * for silence and for the listener's own recordings. Returns the country once, when its time is full.
     */
    fun tick(now: Long, playing: String?): String? {
        val since = now - lastAt
        lastAt = now
        if (playing == null) return null
        val silence = soundAt?.let { now - it }
        val goesOn = silence != null && silence == since
        soundAt = now
        if (playing != country || silence == null || silence > LONG_SILENCE_MS) {
            country = playing
            heardMs = 0
            return null
        }
        val before = heardMs
        // the time between two looks counts only when it sounded at both
        if (goesOn) heardMs += since
        return playing.takeIf { before < NEEDED_MS && heardMs >= NEEDED_MS }
    }

    companion object {
        const val NEEDED_MS = 5 * 60_000L
        const val LONG_SILENCE_MS = 10 * 60_000L
    }
}
