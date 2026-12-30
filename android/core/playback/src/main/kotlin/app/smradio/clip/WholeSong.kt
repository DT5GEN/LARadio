package app.smradio.clip

/**
 * A song read once and kept, so that a piece of it is there at once wherever the finger stops (D-248). It is filled from
 * its beginning by one thread, and pieces are taken by another one meanwhile.
 */
class WholeSong(private val rate: Int, lengthMs: Long, room: SoundRoom = SoundRoom.MEMORY) {
    // the length of a recording is known in whole seconds
    private val laid = LaidSound(rate, ((lengthMs + 1_000) * rate / 1000).toInt(), 0, room)
    @Volatile private var whole = false

    fun put(from: ShortArray, count: Int, channels: Int, us: Long) = laid.put(from, count, channels, us.coerceAtLeast(0))

    fun over() { whole = true }

    /** Null: it has not been read so far. */
    fun piece(range: ClipRange): Pcm? {
        val from = (range.startMs * rate / 1000).toInt()
        val to = (range.endMs * rate / 1000).toInt()
        val there = laid.filled
        if (to > there && !whole || from >= there) return null
        return laid.pcm.part(from, minOf(to, there) - from)
    }

    /** The piece to be listened to at once: its beginning is there, the rest comes faster than it is played. Null: not even the beginning. */
    fun begun(range: ClipRange): Pcm? {
        val from = (range.startMs * rate / 1000).toInt()
        val count = (range.lengthMs * rate / 1000).toInt()
        return if (laid.filled < from + minOf(count, rate * FIRST_MS / 1000)) null else laid.pcm.part(from, count)
    }

    companion object {
        private const val FIRST_MS = 400
        /** longer than this a recording is read piece by piece */
        fun fits(lengthMs: Long): Boolean = lengthMs <= MOST_MS
        private const val MOST_MS = 12 * 60_000L
    }
}
