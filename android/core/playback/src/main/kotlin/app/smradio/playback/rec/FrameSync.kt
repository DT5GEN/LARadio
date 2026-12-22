package app.smradio.playback.rec

/**
 * Finds where a clean audio frame begins. A song boundary (and an ICY metadata block) almost never falls on a
 * frame boundary, so a file cut at that point starts with a half frame; Android's AAC (ADTS) reader refuses
 * such a file outright ("не воспроизводится"), MP3 players have to guess. We drop the half frame.
 */
object FrameSync {
    /** Give up looking after this many bytes and keep everything. */
    const val GIVE_UP = 24 * 1024

    /**
     * Offset of the first frame in b[0 until n] that is confirmed by a valid frame header right after it,
     * or -1 when there is not enough data yet.
     */
    fun find(ext: String, b: ByteArray, n: Int): Int = when (ext) {
        "aac" -> scan(b, n) { bb, i, nn -> adtsLen(bb, i, nn) }
        "mp3" -> scan(b, n) { bb, i, nn -> mp3Len(bb, i, nn) }
        "ogg" -> oggStart(b, n)
        else -> 0
    }

    private fun scan(b: ByteArray, n: Int, len: (ByteArray, Int, Int) -> Int): Int {
        var i = 0
        while (i + 8 <= n) {
            val l = len(b, i, n)
            if (l > 0) {
                val next = i + l
                if (next + 8 > n) return -1 // cannot confirm yet
                if (len(b, next, n) > 0) return i
            }
            i++
        }
        return -1
    }

    private fun oggStart(b: ByteArray, n: Int): Int {
        var i = 0
        while (i + 5 <= n) {
            if (b[i] == 'O'.code.toByte() && b[i + 1] == 'g'.code.toByte() && b[i + 2] == 'g'.code.toByte() &&
                b[i + 3] == 'S'.code.toByte() && b[i + 4].toInt() == 0
            ) return i
            i++
        }
        return -1
    }

    /** Length of the ADTS frame that starts at i, or -1. */
    private fun adtsLen(b: ByteArray, i: Int, n: Int): Int {
        if (i + 7 > n) return -1
        if ((b[i].toInt() and 0xFF) != 0xFF || (b[i + 1].toInt() and 0xF6) != 0xF0) return -1
        if (((b[i + 2].toInt() shr 2) and 0xF) > 12) return -1
        val len = ((b[i + 3].toInt() and 3) shl 11) or ((b[i + 4].toInt() and 0xFF) shl 3) or ((b[i + 5].toInt() and 0xFF) shr 5)
        return if (len >= 7) len else -1
    }

    private val BITRATE = arrayOf(
        intArrayOf(0, 32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448), // MPEG1 layer I
        intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384), // MPEG1 layer II
        intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320), // MPEG1 layer III
        intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256), // MPEG2/2.5 layer I
        intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160), // MPEG2/2.5 layers II, III
    )
    private val SAMPLE_RATE = arrayOf(
        intArrayOf(44100, 48000, 32000),
        intArrayOf(22050, 24000, 16000),
        intArrayOf(11025, 12000, 8000),
    )

    /** Length of the MPEG audio frame that starts at i, or -1. */
    private fun mp3Len(b: ByteArray, i: Int, n: Int): Int = if (i + MPEG_HEADER > n) -1 else mpegFrame(b, i)?.bytes ?: -1

    /** Bytes of an MPEG audio frame header. */
    const val MPEG_HEADER = 4

    /** The ADTS (AAC) frame whose 7 header bytes are at [i], or null when it is not a header. */
    fun adtsFrame(b: ByteArray, i: Int): MpegFrame? {
        val len = adtsLen(b, i, b.size)
        val rate = ADTS_RATE.getOrNull((b[i + 2].toInt() shr 2) and 0xF)
        return if (len < 0 || rate == null) null else MpegFrame(len, 1024 * ((b[i + 6].toInt() and 3) + 1), rate)
    }

    private val ADTS_RATE = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

    /** One audio frame: its length in [bytes] with the header, and how much sound it holds. */
    class MpegFrame(val bytes: Int, val samples: Int, val sampleRate: Int)

    /** The MPEG audio frame whose [MPEG_HEADER] bytes are at [i], or null when it is not a header. */
    fun mpegFrame(b: ByteArray, i: Int): MpegFrame? {
        val b1 = b[i + 1].toInt() and 0xFF
        val b2 = b[i + 2].toInt() and 0xFF
        if ((b[i].toInt() and 0xFF) != 0xFF || (b1 and 0xE0) != 0xE0) return null
        val ver = (b1 shr 3) and 3 // 3 = MPEG1, 2 = MPEG2, 0 = MPEG2.5, 1 = reserved
        val layer = (b1 shr 1) and 3 // 3 = I, 2 = II, 1 = III, 0 = reserved
        if (ver == 1 || layer == 0) return null
        val bi = b2 shr 4
        val si = (b2 shr 2) and 3
        val pad = (b2 shr 1) and 1
        if (bi == 0 || bi == 15 || si == 3) return null
        val v1 = ver == 3
        val row = if (v1) 3 - layer else if (layer == 3) 3 else 4
        val br = BITRATE[row][bi] * 1000
        val sr = SAMPLE_RATE[if (v1) 0 else if (ver == 2) 1 else 2][si]
        return when {
            layer == 3 -> MpegFrame((12 * br / sr + pad) * 4, 384, sr)
            layer == 2 || v1 -> MpegFrame(144 * br / sr + pad, 1152, sr)
            else -> MpegFrame(72 * br / sr + pad, 576, sr)
        }
    }
}
