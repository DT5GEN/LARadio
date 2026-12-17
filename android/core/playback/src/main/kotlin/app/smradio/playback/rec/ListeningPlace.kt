package app.smradio.playback.rec

import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Where in the recorder's buffer the sound the listener hears now is (D-162). The player holds minutes of audio that
 * was received and not played yet, so this is not the end of the buffer.
 */
data class ListeningPlace(
    /** the byte that is heard, counted like [StreamBuffer.total] */
    val abs: Long,
    /** the title mark it belongs to, null before the first mark */
    val mark: StreamMark?,
    /** the mark after it: received, not heard yet */
    val next: StreamMark?,
    val how: How,
    /** the mark the bitrate alone points at (for the log) */
    val byRate: StreamMark?,
) {
    enum class How {
        /** by the bitrate: the player has not named a title yet */
        RATE,
        /** by the bitrate, and the title the player shows is the same */
        TITLE_AGREES,
        /** the title the player shows is another one: the place is moved into that song */
        TITLE,
        /** the title the player shows is not among the marks: by the bitrate */
        TITLE_UNKNOWN,
    }

    /**
     * The buffer must not lose anything from here on: the song heard now, so REC can save it whole, and all that is not
     * heard yet. A title that began more than [maxBehind] bytes ago, or would take the buffer over [maxBytes], does
     * not count: then only what is not heard yet is kept.
     */
    fun keepFrom(maxBehind: Long, total: Long, maxBytes: Long): Long {
        val begin = mark?.absPos ?: return abs
        return if (abs - begin <= maxBehind && total - begin <= maxBytes) begin else abs
    }

    companion object {
        /**
         * The end of [buf] minus the [aheadMs] the player still holds, at [bytesPerSec] of the stream. [heardTitle] is
         * the title the player announced when its sound came: when the estimate is in another song, the closest byte of
         * the heard song is taken.
         */
        fun find(buf: StreamBuffer, aheadMs: Long, bytesPerSec: Double, heardTitle: String?): ListeningPlace {
            val marks = buf.marks
            val estimate = (buf.total - (aheadMs / 1000.0 * bytesPerSec).roundToLong()).coerceIn(buf.start, buf.total)
            val byRate = marks.lastOrNull { it.absPos <= estimate }
            fun place(abs: Long, how: How) =
                ListeningPlace(abs, marks.lastOrNull { it.absPos <= abs }, marks.firstOrNull { it.absPos > abs }, how, byRate)

            if (heardTitle == null) return place(estimate, How.RATE)
            if (byRate?.title == heardTitle) return place(estimate, How.TITLE_AGREES)
            val nearest = marks.indices.filter { marks[it].title == heardTitle }.mapNotNull { i ->
                val from = maxOf(marks[i].absPos, buf.start)
                val to = marks.getOrNull(i + 1)?.let { it.absPos - 1 } ?: buf.total
                if (from > to) null else estimate.coerceIn(from, to)
            }.minByOrNull { abs(it - estimate) }
            return if (nearest == null) place(estimate, How.TITLE_UNKNOWN) else place(nearest, How.TITLE)
        }
    }
}
