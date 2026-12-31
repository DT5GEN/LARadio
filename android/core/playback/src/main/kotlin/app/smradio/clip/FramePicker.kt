package app.smradio.clip

/** Which picture of a video is seen at a moment (D-264). When the video is over its last picture stands: it does not begin anew by itself. */
class FramePicker(private val from: Frames) {
    /** [us]: when it is to be seen, from the beginning of the video on. */
    class Picture(val id: Int, val us: Long)

    /** What decodes the video. */
    interface Frames {
        /** The next picture; null: there are no more, or it is not wanted any more. */
        fun next(alive: () -> Boolean): Picture?
        /** The picture is not needed any more; [seen]: it is shown now. */
        fun give(id: Int, seen: Boolean)
        /** On from the last place before [us] where a picture stands by itself. */
        fun seek(us: Long)
    }

    private var hand: Picture? = null
    private var over = false
    private var asked = 0L
    private var seen = false
    /** when the picture that is shown was to be seen */
    var shownUs = 0L
        private set

    /** Shows what is seen [us] after the beginning; false: there is nothing yet. */
    fun at(us: Long, alive: () -> Boolean): Boolean {
        if (us < asked - BACK_US || us > asked + FAR_US) {
            hand?.let { from.give(it.id, false) }
            hand = null
            from.seek(us)
            over = false
            seen = false
        }
        asked = us
        var show: Picture? = null
        while (alive()) {
            val next = hand ?: (if (over) null else from.next(alive)).also { if (it == null) over = alive() } ?: break
            hand = next
            if (next.us > us && (seen || show != null)) break
            show?.let { from.give(it.id, false) }
            show = next
            hand = null
            if (next.us > us) break
        }
        show?.let { from.give(it.id, true); shownUs = it.us; seen = true }
        return seen
    }

    private companion object {
        /** the clock of the sound trembles a little */
        const val BACK_US = 200_000L
        /** nearer than this it is walked to: a place to begin from is seldom so near */
        const val FAR_US = 1_500_000L
    }
}
