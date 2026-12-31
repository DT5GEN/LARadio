package app.smradio.clip

/** Where the lines of the song are seen: [IN] the video and while it is filmed, by [ME] while it is filmed, nowhere. */
enum class LineShow { IN, ME, OUT }

/**
 * The lines of a song as they are seen in its video, by the place in the piece [startMs], [lengthMs] (D-257). [lines]: when
 * each is sung in the recording, and its words; an empty one: the voice is silent from here on. When a single word is sung
 * nobody knows, so only whole lines change.
 */
class SungLines(lines: List<Pair<Long, String>>, startMs: Long = 0, lengthMs: Long = Long.MAX_VALUE / 2) {
    /** What is on the screen at once; [sung] null: the voice is silent, [next] waits. */
    data class Card(val sung: String?, val next: List<String>)

    /** [shown]: 0..1, while one card goes over into the other */
    data class Seen(val card: Card, val shown: Float)

    private class Sung(val begin: Long, val end: Long, val text: String)
    private class Change(val from: Long, val card: Card?)

    private val changes: List<Change>

    /** the first card with a line that is sung, to show what the video will look like; null: nothing is sung in this piece */
    val sample: Card?
    val any: Boolean get() = sample != null

    init {
        val all = lines.sortedBy { it.first }.map { it.first - startMs to it.second.trim() }
            // a translation has the same time as its line
            .groupBy { it.first }.map { (at, same) -> at to (same.firstOrNull { it.second.isNotEmpty() } ?: same.first()).second }
        val sung = all.mapIndexedNotNull { i, (begin, text) ->
            val next = all.getOrNull(i + 1)?.first
            val end = if (next == null || next - begin > LONGEST_MS + BREAK_MS) begin + LONGEST_MS else next
            if (text.isEmpty() || end <= 0) null else Sung(begin, end, text)
        }
        /** those that come after [i] without a break */
        fun after(i: Int): List<String> = buildList {
            var k = i
            while (size < NEXT && k + 1 < sung.size && sung[k + 1].begin - sung[k].end <= BREAK_MS) add(sung[++k].text)
        }
        val found = ArrayList<Change>()
        for ((i, s) in sung.withIndex()) {
            val quiet = sung.getOrNull(i - 1)?.end
            val waits = Card(null, (listOf(s.text) + after(i)).take(NEXT))
            if (quiet == null || s.begin - quiet > BREAK_MS) { if (s.begin >= 0) found += Change(s.begin - BEFORE_MS, waits) }
            else if (s.begin > quiet) found += Change(quiet, waits)
            found += Change(s.begin, Card(s.text, after(i)))
            val on = sung.getOrNull(i + 1)
            if (on == null || on.begin - s.end > BREAK_MS) found += Change(s.end, null)
        }
        // what is there at the first sound is there before it
        changes = found.mapIndexed { i, c -> if (i == 0 && c.from <= 0) Change(Long.MIN_VALUE / 2, c.card) else c }
        sample = changes.firstOrNull { it.card?.sung != null && it.from < lengthMs }?.card
    }

    /** What is seen [ms] after the beginning of the piece; less than 0: before it. */
    fun at(ms: Long): List<Seen> {
        val i = changes.indexOfLast { it.from <= ms }
        val now = changes.getOrNull(i)?.card
        val next = changes.getOrNull(i + 1)
        val part = if (next == null || next.from - ms >= FADE_MS) 0f else 1 - (next.from - ms).toFloat() / FADE_MS
        return listOfNotNull(now?.takeIf { part < 1 }?.let { Seen(it, 1 - part) }, next?.card?.takeIf { part > 0 }?.let { Seen(it, part) })
    }

    companion object {
        val NONE = SungLines(emptyList())
        /** one card goes over into the other, and is there when it is sung */
        const val FADE_MS = 180L
        /** a longer one is a break: no words in it */
        private const val BREAK_MS = 5_000L
        private const val BEFORE_MS = 2_000L
        /** a line that nothing ends is not sung longer */
        private const val LONGEST_MS = 7_000L
        /** lines after the sung one */
        private const val NEXT = 2
    }
}
