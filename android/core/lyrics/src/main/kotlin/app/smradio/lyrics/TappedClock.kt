package app.smradio.lyrics

/**
 * The position in the song when the radio does not give it: the listener tapped the line being sung, [lineMs] into
 * the song, when the moment [atMs] of the broadcast was heard, and may have moved it since with the timing buttons by [shiftMs].
 */
data class TappedClock(val lineMs: Long, val atMs: Long, val shiftMs: Long = 0) {
    /** [nowMs]: the moment heard now, on the same clock as [atMs]. One read just before the tap counts as the tap: the line above must not light up for a moment. */
    fun at(nowMs: Long): Long = lineMs + shiftMs + (nowMs - atMs).coerceAtLeast(0)

    fun shifted(byMs: Long) = copy(shiftMs = shiftMs + byMs)
}
