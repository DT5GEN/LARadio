package app.smradio.playback.rec

/**
 * How much AAC audio has gone by, counted from ADTS frame headers. HLS segments arrive in bursts, so the time
 * between bytes says nothing about the bitrate; the frames do (1024 samples each at the header's sample rate).
 */
class AdtsClock {
    /** frames counted so far */
    var frames = 0L
        private set
    private var samples = 0L
    private var rate = 0
    var bytes = 0L
        private set

    private val head = ByteArray(7)
    private var have = 0
    /** bytes of the current frame still to step over */
    private var skip = 0

    /** milliseconds of audio counted so far */
    val ms: Long get() = if (rate == 0) 0 else samples * 1000 / rate

    /** Audio bytes per second of audio, or null below two seconds counted. */
    fun bytesPerSec(): Double? = if (ms < 2_000) null else bytes * 1000.0 / ms

    fun feed(b: ByteArray, off: Int, n: Int) {
        bytes += n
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
            if (have == 1 && head[0] != 0xFF.toByte()) { have = 0; continue }
            if (have < head.size) continue
            val len = frameLength()
            if (len < head.size) {
                // not a frame header: drop one byte and look again
                System.arraycopy(head, 1, head, 0, head.size - 1)
                have = head.size - 1
                continue
            }
            frames++
            samples += 1024L * ((head[6].toInt() and 0x03) + 1)
            have = 0
            skip = len - head.size
        }
    }

    fun reset() {
        frames = 0; samples = 0; rate = 0; bytes = 0; have = 0; skip = 0
    }

    /** Frame length from the header in [head], or -1 when it is not an ADTS header. */
    private fun frameLength(): Int {
        val h1 = head[1].toInt() and 0xFF
        if (head[0] != 0xFF.toByte() || h1 and 0xF6 != 0xF0) return -1
        val r = RATES.getOrNull(head[2].toInt() shr 2 and 0x0F) ?: return -1
        rate = r
        return (head[3].toInt() and 0x03 shl 11) or (head[4].toInt() and 0xFF shl 3) or (head[5].toInt() and 0xE0 shr 5)
    }

    private companion object {
        val RATES = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350).toList()
    }
}
