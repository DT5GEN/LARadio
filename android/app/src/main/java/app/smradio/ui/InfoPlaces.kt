package app.smradio.ui

/**
 * Where each thing of the small line of the display stands, upright (D-283), in pixels of the line: the stream at the left,
 * ON AIR in the middle of what is left before the buffer, the buffer on the axis of ▶, the word of the lyrics between it and
 * the time of the recording, that time on the axis of REC. What changes its width grows to both sides of its axis; the room of
 * the word is counted from the longest it may have beside it, so it stays where it is.
 */
internal data class InfoPlaces(
    val stream: Stream,
    /** the middle of ON AIR; null: there is no room for it, or the sound is not live */
    val air: Float?,
    /** the left edge of the word, its width, and is there room for the note */
    val word: Float,
    val wordWide: Float,
    val note: Boolean,
    /** of the letters */
    val scale: Float,
) {
    /** "128K · AAC", "128K" alone, or nothing (D-286) */
    enum class Stream { WHOLE, RATE, NONE }

    val wordEnd: Float get() = word + wordWide

    /** [air] 0: not live. [buffer]: what it may be now, [longest]: in any state. [time]: of a recording shorter than an hour. */
    class Widths(val whole: Float, val rate: Float, val air: Float, val buffer: Float, val longest: Float, val word: Float, val plain: Float, val time: Float)

    companion object {
        /** [play], [rec]: the axes of the keys; [edge]: as far as the time may go; [at]: the widths with letters of this scale. */
        fun of(play: Float, rec: Float, edge: Float, gap: Float, at: (Float) -> Widths): InfoPlaces {
            var scale = 1f
            while (true) {
                val w = at(scale)
                val from = play + w.longest / 2 + gap
                val room = rec - minOf(w.time / 2, edge - rec) - gap - from
                val note = w.word <= room
                if (!note && w.plain > room && scale > LEAST) { scale -= STEP; continue }
                val wide = if (note) w.word else w.plain
                val before = play - w.buffer / 2
                // the codec gives way first, then the bitrate, then ON AIR: the light over ▶ is green anyway
                val air = w.air > 0 && w.air + gap <= before
                val left = before - gap - if (air) w.air + gap else 0f
                val stream = if (w.whole <= left) Stream.WHOLE else if (w.rate <= left) Stream.RATE else Stream.NONE
                val start = when (stream) { Stream.WHOLE -> w.whole; Stream.RATE -> w.rate; Stream.NONE -> 0f }
                return InfoPlaces(stream, if (air) (start + before) / 2 else null, from + (room - wide) / 2, wide, note, scale)
            }
        }

        private const val LEAST = 0.6f
        private const val STEP = 0.04f
    }
}
