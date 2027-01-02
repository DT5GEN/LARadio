package app.smradio.playback.dsp

/**
 * The levels of the last seconds, each with the time of its sound: the sound is measured long before it is heard. One thread
 * writes, another reads; nothing is created on the way.
 */
class LevelTrail(private val size: Int = 1024) {
    private val times = LongArray(size)
    private val levels = FloatArray(size * MeterScale.BANDS)
    /** how many are complete; the one after them is being written */
    @Volatile private var written = 0
    /** how many of them still count */
    @Volatile private var first = 0

    /** The next ten milliseconds start at [timeUs]. */
    fun begin(timeUs: Long) {
        times[written % size] = timeUs
        val at = written % size * MeterScale.BANDS
        levels.fill(MeterScale.NOTHING, at, at + MeterScale.BANDS)
    }

    /** [back]: so many steps before the last begun one. */
    fun set(back: Int, band: Int, db: Float) {
        val at = written - back
        if (at >= first) levels[at % size * MeterScale.BANDS + band] = db
    }

    fun publish() { written++ }

    /** What was written belongs to another place of the sound. */
    fun clear() { first = written }

    /** Raises [into] to the loudest of what sounds after [afterUs] and not later than [uptoUs]. */
    fun loudest(afterUs: Long, uptoUs: Long, into: FloatArray) {
        var i = written - 1
        val last = maxOf(first, written - size + SPARE)
        while (i >= last) {
            val slot = i % size
            val t = times[slot]
            if (t <= afterUs) return
            if (t <= uptoUs) for (b in into.indices) into[b] = maxOf(into[b], levels[slot * MeterScale.BANDS + b])
            i--
        }
    }

    private companion object {
        /** the oldest may be written over while they are read */
        const val SPARE = 64
    }
}
