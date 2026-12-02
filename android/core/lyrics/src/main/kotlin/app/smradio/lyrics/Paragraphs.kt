package app.smradio.lyrics

/**
 * Paragraphs of a song (what one tap translates): a blank line or, for timed lines, a pause longer than [GAP_MS]
 * between sung lines starts a new one; a run longer than [MAX_LINES] is cut into parts of four lines, so one tap
 * never covers half a song. Blank lines belong to no paragraph.
 */
object Paragraphs {
    const val GAP_MS = 7_000L
    const val MAX_LINES = 8
    private const val PART = 4

    /** Line indices of each paragraph. */
    fun of(lines: List<LrcLine>, timed: Boolean): List<List<Int>> {
        val out = ArrayList<List<Int>>()
        var cur = ArrayList<Int>()
        fun close() {
            if (cur.isEmpty()) return
            if (cur.size > MAX_LINES) out.addAll(cur.chunked(PART)) else out.add(cur)
            cur = ArrayList()
        }
        for ((i, line) in lines.withIndex()) {
            if (line.text.isBlank()) { close(); continue }
            if (timed && cur.isNotEmpty() && line.timeMs - lines[cur.last()].timeMs > GAP_MS) close()
            cur.add(i)
        }
        close()
        return out
    }

    fun text(lines: List<LrcLine>, paragraph: List<Int>): String = paragraph.joinToString("\n") { lines[it].text }

    /** The translation of a paragraph per line: line by line when the line counts match, otherwise whole on the first line. */
    fun spread(paragraph: List<Int>, translation: String): Map<Int, String> {
        val parts = translation.split('\n')
        return if (parts.size == paragraph.size) paragraph.zip(parts.map { it.trim() }).toMap()
        else paragraph.mapIndexed { k, line -> line to if (k == 0) translation.trim() else "" }.toMap()
    }
}
