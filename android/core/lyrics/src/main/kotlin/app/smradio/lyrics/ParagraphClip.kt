package app.smradio.lyrics

/**
 * The piece of a recording one paragraph covers. Lyrics time = recording position + offset, so a line at `t` is
 * heard at `t - offset`. The piece starts [LEAD_MS] before the first line (the singer often comes in a little early)
 * and ends at the line after the paragraph (in LRC often an empty line where the singing stops) plus [TAIL_MS];
 * after the last paragraph of the song it plays [LAST_MS] more.
 */
object ParagraphClip {
    const val LEAD_MS = 400L
    const val TAIL_MS = 300L
    const val LAST_MS = 6_000L

    data class Range(val startMs: Long, val endMs: Long)

    fun of(lines: List<LrcLine>, paragraph: List<Int>, offsetMs: Long, durationMs: Long?): Range? {
        if (paragraph.isEmpty()) return null
        val first = lines[paragraph.first()].timeMs
        val after = lines.getOrNull(paragraph.last() + 1)?.timeMs?.plus(TAIL_MS) ?: (lines[paragraph.last()].timeMs + LAST_MS)
        val start = (first - offsetMs - LEAD_MS).coerceAtLeast(0)
        var end = after - offsetMs
        if (durationMs != null) end = end.coerceAtMost(durationMs)
        return if (end <= start) null else Range(start, end)
    }
}
