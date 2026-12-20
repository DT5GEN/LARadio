package app.smradio.lyrics

/**
 * The lit line as the song goes ([LyricsSync] with a memory): the position may tremble back over the start of a line,
 * and the light would flicker between two lines. It returns to an earlier line only when the position is more than
 * [backMs] before the lit one (a seek), or when the listener has changed the timing.
 */
class LineTracker(private val backMs: Long = 1_500) {
    private var lines: List<LrcLine>? = null
    private var timing: Any? = null
    private var last = -1

    /** [timing] is what the listener sets (the offset, the tapped line): a new value is followed at once. */
    fun at(lines: List<LrcLine>, positionMs: Long?, timing: Any? = null): Int {
        if (lines !== this.lines || timing != this.timing || positionMs == null) last = -1
        this.lines = lines
        this.timing = timing
        if (positionMs == null) return -1
        val found = LyricsSync.indexAt(lines, positionMs)
        if (found >= last || lines[last].timeMs - positionMs > backMs) last = found
        return last
    }
}
