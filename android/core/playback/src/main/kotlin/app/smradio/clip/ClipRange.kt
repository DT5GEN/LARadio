package app.smradio.clip

/** The piece of a recording that is sent (D-242). */
data class ClipRange(val startMs: Long, val lengthMs: Long) {
    val endMs: Long get() = startMs + lengthMs

    /** The beginning is moved, the end stays. */
    fun from(ms: Long, songMs: Long): ClipRange = if (songMs <= LEAST_MS) this else ms.coerceIn((endMs - MOST_MS).coerceAtLeast(0), (endMs - LEAST_MS).coerceAtLeast(0)).let { ClipRange(it, endMs - it) }

    /** The end is moved, the beginning stays. */
    fun until(ms: Long, songMs: Long): ClipRange = if (songMs <= LEAST_MS) this else {
        val last = (startMs + MOST_MS).coerceAtMost(songMs)
        ClipRange(startMs, ms.coerceIn((startMs + LEAST_MS).coerceAtMost(last), last) - startMs)
    }

    companion object {
        /** seconds to choose from */
        val LENGTHS = listOf(15, 30, 60)
        private const val USUAL_MS = 30_000L
        const val LEAST_MS = 5_000L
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

/** Which part of the piece a finger has taken on the bar of the song; everything in dp from the beginning of the song. */
enum class ClipGrip {
    START, MIDDLE, END, NOTHING;

    companion object {
        /** so far beyond both ends of the song the bar still feels the finger */
        const val AROUND = 28f
        private const val EDGE = 40f
        private const val INSIDE = 10f
        private const val LEAST_MIDDLE = 8f

        /**
         * The piece is [from]..[to] on a bar [width] wide. An edge has [EDGE] for the finger, most of it outside the piece,
         * where its knob is drawn; where the song ends there is less room outside, and it takes more of the inside.
         */
        fun of(x: Float, from: Float, to: Float, width: Float): ClipGrip {
            val spare = (to - from - LEAST_MIDDLE).coerceAtLeast(0f)
            // what is wanted inside: more where the outside is short
            val wantFirst = maxOf(INSIDE, EDGE - from - AROUND)
            val wantLast = maxOf(INSIDE, EDGE - (width - to) - AROUND)
            val first = if (wantFirst >= wantLast) minOf(wantFirst, maxOf(spare / 2, spare - wantLast, if (wantFirst > wantLast) spare else 0f)) else minOf(wantFirst, (spare - wantLast).coerceAtLeast(0f))
            val last = minOf(wantLast, spare - first)
            val before = minOf(EDGE - first, from + AROUND)
            val after = minOf(EDGE - last, width + AROUND - to)
            return when {
                x < from - before || x > to + after -> NOTHING
                x <= from + first -> START
                x >= to - last -> END
                else -> MIDDLE
            }
        }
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

    fun bytes(ms: Long, own: Boolean): Long = ms * (bits(ms, own) + SOUND_BITS) / 8_000
    fun soundBytes(ms: Long): Long = ms * SOUND_BITS / 8_000

    /** Everything that lies on the phone at once when so much is filmed and then made: the raw video, the voice and what it takes to clean it, the ready file. */
    fun filming(ms: Long): Long = ms * rawBits(ms) / 8_000 + ms * 90 * 5 + bytes(ms, own = true)
}
