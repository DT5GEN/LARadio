package app.smradio.lyrics

/** Which line of synced lyrics is sung at a position in the song. */
object LyricsSync {
    /** Index of the last line whose time has come, or -1 before the first line. [lines] are in time order. */
    fun indexAt(lines: List<LrcLine>, positionMs: Long): Int {
        var lo = 0
        var hi = lines.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= positionMs) { found = mid; lo = mid + 1 } else hi = mid - 1
        }
        return found
    }
}
