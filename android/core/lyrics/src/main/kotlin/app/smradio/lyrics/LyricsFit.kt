package app.smradio.lyrics

/**
 * Whether the times of a text can belong to a recording. A station may name a song some seconds after it began: the
 * recording then starts inside the song, and every line would be lit too early or too late without a word about it.
 */
object LyricsFit {
    /** the last word may be cut off, and the times are rounded */
    private const val SLACK_MS = 2_000L

    /** The last sung line comes after the end of the recording (lyrics time = recording position + [offsetMs]). */
    fun runsPast(lines: List<LrcLine>, durationMs: Long?, offsetMs: Long): Boolean {
        val last = lines.lastOrNull { it.text.isNotBlank() } ?: return false
        return durationMs != null && last.timeMs - offsetMs > durationMs + SLACK_MS
    }
}
