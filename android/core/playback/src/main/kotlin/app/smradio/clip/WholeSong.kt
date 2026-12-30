package app.smradio.clip

/**
 * A song read once and kept, so that a piece of it is there at once wherever the finger stops (D-248). It is filled from
 * its beginning by one thread, and pieces are taken by another one meanwhile.
 */
class WholeSong(private val rate: Int, private val lengthMs: Long) {
    // the length of a recording is known in whole seconds
    private val samples = ShortArray((((lengthMs + 1_000) * rate / 1000).toInt()) * 2)
    @Volatile private var filled = 0
    @Volatile private var whole = false

    /** [count] samples of all [channels] that belong to the place [us]. */
    fun put(from: ShortArray, count: Int, channels: Int, us: Long) {
        // a gap in the file stays silent, and what comes twice is laid over itself
        val at = (us.coerceAtLeast(0) * rate / 1_000_000 * 2).coerceAtMost(samples.size.toLong()).toInt()
        filled = maxOf(filled, at + Pcm.stereo(from, count, channels, samples, at))
    }

    fun over() { whole = true }

    /** Null: it has not been read so far. */
    fun piece(range: ClipRange): Pcm? {
        val from = (range.startMs * rate / 1000).toInt() * 2
        val to = (range.endMs * rate / 1000).toInt() * 2
        val there = filled
        if (to > there && !whole || from >= there) return null
        return Pcm(rate, samples.copyOfRange(from, minOf(to, there)))
    }

    companion object {
        /** longer than this, or without room for it, a song is read piece by piece */
        fun fits(lengthMs: Long, rate: Int, room: Long): Boolean = lengthMs <= MOST_MS && lengthMs * rate / 1000 * 4 < room / 3
        private const val MOST_MS = 10 * 60_000L
    }
}
