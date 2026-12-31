package app.smradio.clip

/** The piece of a recording that is sent (D-242). */
data class ClipRange(val startMs: Long, val lengthMs: Long) {
    val endMs: Long get() = startMs + lengthMs

    /** The beginning is moved, the end stays; [most]: no longer than this. */
    fun from(ms: Long, songMs: Long, most: Long = MOST_MS): ClipRange = if (songMs <= least(most)) this else ms.coerceIn((endMs - most).coerceAtLeast(0), (endMs - least(most)).coerceAtLeast(0)).let { ClipRange(it, endMs - it) }

    /** The end is moved, the beginning stays. */
    fun until(ms: Long, songMs: Long, most: Long = MOST_MS): ClipRange = if (songMs <= least(most)) this else {
        val last = (startMs + most).coerceAtMost(songMs)
        ClipRange(startMs, ms.coerceIn((startMs + least(most)).coerceAtMost(last), last) - startMs)
    }

    companion object {
        /** seconds to choose from */
        val LENGTHS = listOf(15, 30, 60)
        private const val USUAL_MS = 30_000L
        const val LEAST_MS = 5_000L
        /** a video may be shorter than that, and the piece with it */
        fun least(most: Long): Long = minOf(LEAST_MS, most)
        /** a broadcast may be hours long: what is made of it has an end */
        const val MOST_MS = 600_000L

        /** Before the listener has chosen: from a third of the song; where the chorus is nobody guesses. */
        fun first(songMs: Long, lengthMs: Long = USUAL_MS): ClipRange = at(songMs, lengthMs, songMs / 3)

        /** All of it, as far as it may go. */
        fun whole(songMs: Long): ClipRange = at(songMs, MOST_MS, 0)

        /** The piece from [startMs], moved so that it is whole; a song shorter than the piece goes entire. */
        fun at(songMs: Long, lengthMs: Long, startMs: Long): ClipRange {
            val length = lengthMs.coerceIn(0, MOST_MS).coerceAtMost(songMs.coerceAtLeast(0))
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

/** What of the piece a finger has taken: one of its edges on the track, all of it on the line under the track (D-256). Places in dp from the beginning of the song. */
enum class ClipGrip {
    START, END, ALL;

    /** The finger has gone [byMs] along the song since it took [piece]. */
    fun moved(piece: ClipRange, songMs: Long, byMs: Long, most: Long = ClipRange.MOST_MS): ClipRange = when (this) {
        START -> piece.from(piece.startMs + byMs, songMs, most)
        END -> piece.until(piece.endMs + byMs, songMs, most)
        ALL -> ClipRange.at(songMs, piece.lengthMs, piece.startMs + byMs)
    }

    /** It may not go as far as the finger. */
    fun stuck(piece: ClipRange, songMs: Long, byMs: Long, most: Long = ClipRange.MOST_MS): Boolean = moved(piece, songMs, byMs, most).let {
        if (this == END) it.endMs != piece.endMs + byMs else it.startMs != piece.startMs + byMs
    }

    companion object {
        /** so far beyond both ends of the song the bar still feels the finger */
        const val AROUND = 28f
        /** how wide the handle of the whole piece is */
        const val HANDLE = 40f
        private const val ARROW = 9f

        /** The nearer edge of the piece [from]..[to], outside of it as well. */
        fun of(x: Float, from: Float, to: Float): ClipGrip = if (x < (from + to) / 2) START else END

        /** The middle of the handle: under the piece, but all of it on the screen; the song is [width] wide. */
        fun handle(from: Float, to: Float, width: Float): Float = ((from + to) / 2).coerceIn(HANDLE / 2 - AROUND, width + AROUND - HANDLE / 2)

        /** There is room for the arrows beside the handle. */
        fun arrows(from: Float, to: Float): Boolean = to - from >= HANDLE + ARROW * 2
    }
}

/** How much room and time a video takes, told before it is made (D-250). */
object ClipCost {
    private const val SHORT_MS = 60_000L
    private const val SOUND_BITS = 192_000

    /** The drawing stands almost still, a real video does not; what is long is sent with less, or it would not be sent at all. */
    fun bits(ms: Long, own: Boolean): Int = if (ms <= SHORT_MS) (if (own) 8_000_000 else 4_000_000) else if (own) 5_000_000 else 2_500_000

    /** Of what comes from the camera: it is encoded once more in the frame, nothing should be lost here. */
    fun rawBits(ms: Long): Int = if (ms <= SHORT_MS) 14_000_000 else 8_000_000

    /** What is long has few bits, and snow, confetti and lamps take up to a quarter more of them ([festive]). */
    fun bytes(ms: Long, own: Boolean, festive: Boolean = false): Long = (ms * (bits(ms, own) + SOUND_BITS) / 8_000).let { if (festive && !own && ms > SHORT_MS) it * 6 / 5 else it }
    fun soundBytes(ms: Long): Long = ms * SOUND_BITS / 8_000

    /** Everything that lies on the phone at once when so much is filmed and then made: the raw video, the voice and what it takes to clean it, the ready file. */
    fun filming(ms: Long): Long = ms * rawBits(ms) / 8_000 + ms * 90 * 5 + bytes(ms, own = true)
}
