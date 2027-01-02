package app.smradio.playback.rec

/**
 * How much MP3 audio has gone by, counted from the frame headers, like [AdtsClock] does for AAC. The time between
 * bytes says nothing: a paused player stops the download and later takes a minute of audio at once (D-162).
 * A frame counts only when another one begins right where it ends, so audio that looks like a header does not.
 */
class MpegClock {
    private var seconds = 0.0
    var bytes = 0L
        private set

    private val head = ByteArray(FrameSync.MPEG_HEADER)
    private var have = 0
    /** bytes of the current frame still to step over */
    private var skip = 0
    /** the last frame seen, not confirmed yet */
    private var pending: FrameSync.MpegFrame? = null

    /** milliseconds of audio counted so far */
    val ms: Long get() = (seconds * 1000).toLong()

    /** Audio bytes per second of audio, or null below two seconds counted. */
    fun bytesPerSec(): Double? = if (seconds < 2.0) null else bytes / seconds

    fun feed(b: ByteArray, off: Int, n: Int) {
        var i = off
        val end = off + n
        while (i < end) {
            if (skip > 0) {
                val k = minOf(skip, end - i)
                skip -= k
                i += k
                continue
            }
            head[have++] = b[i++]
            if (have == 1 && head[0] != 0xFF.toByte()) { have = 0; pending = null; continue }
            if (have < head.size) continue
            val frame = FrameSync.mpegFrame(head, 0)
            if (frame == null) {
                // not a frame header: drop one byte and look again
                pending = null
                System.arraycopy(head, 1, head, 0, head.size - 1)
                have = head.size - 1
                continue
            }
            pending?.let { bytes += it.bytes; seconds += it.samples.toDouble() / it.sampleRate }
            pending = frame
            have = 0
            skip = frame.bytes - head.size
        }
    }

    fun reset() {
        seconds = 0.0; bytes = 0; have = 0; skip = 0; pending = null
    }
}
