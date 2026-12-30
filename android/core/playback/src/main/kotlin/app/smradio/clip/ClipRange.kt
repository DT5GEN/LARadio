package app.smradio.clip

/** The piece of a recording that is sent (D-242). */
data class ClipRange(val startMs: Long, val lengthMs: Long) {
    val endMs: Long get() = startMs + lengthMs

    companion object {
        /** seconds to choose from */
        val LENGTHS = listOf(15, 30, 60)
        const val USUAL_SEC = 30

        /** Before the listener has chosen: from a third of the song; where the chorus is nobody guesses. */
        fun first(songMs: Long, lengthSec: Int = USUAL_SEC): ClipRange = at(songMs, lengthSec, songMs / 3)

        /** The piece from [startMs], moved so that it is whole; a song shorter than the piece goes entire. */
        fun at(songMs: Long, lengthSec: Int, startMs: Long): ClipRange {
            val length = (lengthSec * 1000L).coerceAtMost(songMs.coerceAtLeast(0))
            return ClipRange(startMs.coerceIn(0, (songMs - length).coerceAtLeast(0)), length)
        }

        /**
         * The line of the text sung when the piece begins, or the first one in it. [lines]: time and words, in order;
         * [shiftMs]: where in the text the recording begins.
         */
        fun <T> lineAt(range: ClipRange, lines: List<Pair<Long, T>>, shiftMs: Long = 0): T? {
            val from = range.startMs + shiftMs
            val next = lines.firstOrNull { it.first > from && it.first < from + range.lengthMs }
            val sung = lines.lastOrNull { it.first <= from }
            // the piece was put a moment before it
            if (next != null && next.first - from <= BEFORE_LINE_MS + 50) return next.second
            // a line that is almost over is not the one that is heard
            return if (sung == null || (next != null && next.first - from < ALMOST_MS && from - sung.first > ALMOST_MS)) next?.second else sung.second
        }

        /** Where a piece begins that begins with the line before this place ([forward]: after it); null: there is none. */
        fun <T> toLine(range: ClipRange, songMs: Long, lines: List<Pair<Long, T>>, forward: Boolean): Long? {
            val last = (songMs - range.lengthMs).coerceAtLeast(0)
            val places = lines.filter { it.first >= 0 }.map { (it.first - BEFORE_LINE_MS).coerceAtLeast(0) }.filter { it <= last }
            return if (forward) places.firstOrNull { it > range.startMs + STILL_MS } else places.lastOrNull { it < range.startMs - STILL_MS }
        }

        /** a piece begins a little before the words */
        const val BEFORE_LINE_MS = 200L
        private const val STILL_MS = 50L
        private const val ALMOST_MS = 700L
    }
}
