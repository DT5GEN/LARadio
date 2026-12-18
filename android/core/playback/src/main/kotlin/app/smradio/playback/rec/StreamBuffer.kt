package app.smradio.playback.rec

import kotlin.math.min

/** "A new title starts here": [absPos] counts the audio bytes of the connection. */
data class StreamMark(val absPos: Long, val title: String, val fromStart: Boolean, val music: Boolean)

/**
 * The rolling buffer of the last minutes of a station's audio, with title marks (D-133, moved out of
 * TrackRecorder): kept by age ([keepMs]) and size ([maxBytes]), and as long as the listener still needs it (keepFrom of
 * [append]); positions are absolute byte counts, so a recording can start back in time. Not thread-safe: the recorder holds its lock. Plain Kotlin, times in ms.
 */
class StreamBuffer(private val chunkSize: Int, private val keepMs: Long, private val maxBytes: Long) {
    private class Chunk(val data: ByteArray, val startAbs: Long, val timeMs: Long) { var len = 0 }

    private val chunks = ArrayDeque<Chunk>()
    private val _marks = ArrayDeque<StreamMark>()

    /** all audio bytes received since the buffer was cleared */
    var total = 0L
        private set

    /** the oldest byte still kept */
    val start: Long get() = chunks.firstOrNull()?.startAbs ?: total
    val isEmpty: Boolean get() = chunks.isEmpty()
    val marks: List<StreamMark> get() = _marks

    fun mark(title: String, fromStart: Boolean, music: Boolean) {
        _marks.addLast(StreamMark(total, title, fromStart, music))
    }

    /** [keepFrom]: audio from this position on stays, however old or big it is ([ListeningPlace.keepFrom]). */
    fun append(b: ByteArray, off: Int, n: Int, now: Long, keepFrom: Long = Long.MAX_VALUE) {
        if (n <= 0) return
        var o = off
        var left = n
        while (left > 0) {
            var c = chunks.lastOrNull()
            if (c == null || c.len == c.data.size) {
                c = Chunk(ByteArray(chunkSize), total, now)
                chunks.addLast(c)
            }
            val take = min(left, c.data.size - c.len)
            System.arraycopy(b, o, c.data, c.len, take)
            c.len += take
            o += take
            left -= take
            total += take
        }
        while (chunks.size > 1) {
            val c = chunks.first()
            if (now - c.timeMs <= keepMs && total - c.startAbs <= maxBytes) break
            if (c.startAbs + c.len > keepFrom) break
            chunks.removeFirst()
        }
        // a mark is needed while audio after it is kept; the one covering the oldest byte stays
        while (_marks.size >= 2 && _marks[1].absPos <= start) _marks.removeFirst()
    }

    /** Sends bytes [from, to) that are still kept to [out], in order. */
    fun copy(from: Long, to: Long, out: (ByteArray, Int, Int) -> Unit) {
        for (c in chunks) {
            val cEnd = c.startAbs + c.len
            if (cEnd <= from || c.startAbs >= to) continue
            val a = (maxOf(from, c.startAbs) - c.startAbs).toInt()
            val z = (minOf(to, cEnd) - c.startAbs).toInt()
            out(c.data, a, z - a)
        }
    }

    /**
     * Bytes per second as they come from the network, over the newest chunk that is at least 30 s old; [fallback]
     * before that. Wrong after the download stood still: only for formats [StreamClock] cannot count (D-162).
     */
    fun bytesPerSec(now: Long, fallback: Double): Double {
        for (c in chunks.reversed()) {
            if (now - c.timeMs >= 30_000) return (total - c.startAbs) / ((now - c.timeMs) / 1000.0)
        }
        return fallback
    }

    fun clear() {
        chunks.clear()
        _marks.clear()
    }
}
