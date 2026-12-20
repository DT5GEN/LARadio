package app.smradio.lyrics

/**
 * The position in the song when the radio does not give it: the listener tapped the line being sung, [lineMs] into
 * the song, at [atMs] of the wall clock, and may have moved it since with the timing buttons by [shiftMs].
 */
data class TappedClock(val lineMs: Long, val atMs: Long, val shiftMs: Long = 0) {
    /** A [nowMs] read just before the tap counts as the tap: the line above must not light up for a moment. */
    fun at(nowMs: Long): Long = lineMs + shiftMs + (nowMs - atMs).coerceAtLeast(0)

    fun shifted(byMs: Long) = copy(shiftMs = shiftMs + byMs)
}
