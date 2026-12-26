package app.smradio.alarm

/**
 * "Listen on": the usual player takes over from the ring. The ring stays, its tune at once low, until that player sounds.
 * A station that has not sounded for [WAIT_MS] gives its place to the recordings; when there are none, or they do not
 * sound either, the ring is over.
 */
class HandOver(private var since: Long, private val station: Boolean, private val recordings: Boolean) {
    enum class Step { WAIT, /** said once: the usual player is to play the recordings */ RECORDINGS, /** the usual player sounds */ DONE, GIVE_UP }

    private var asked = false

    /** [plays]: the usual player sounds. */
    fun tick(now: Long, plays: Boolean): Step {
        if (plays) return Step.DONE
        if (station && !asked && now - since < WAIT_MS) return Step.WAIT
        if (!recordings) return Step.GIVE_UP
        if (!asked) { asked = true; since = now; return Step.RECORDINGS }
        return if (now - since < WAIT_MS) Step.WAIT else Step.GIVE_UP
    }

    /** How loud the tune is meanwhile, when the ring wants it at [wanted]. */
    fun tune(wanted: Float?): Float? = wanted?.coerceAtMost(TUNE)

    companion object {
        const val WAIT_MS = 15_000L
        const val TUNE = 0.2f
    }
}
