package app.smradio.playback.rec

/** The bitrate of the stream being received, from its own frames: [MpegClock] for MP3, [AdtsClock] for AAC. */
class StreamClock {
    private val aac = AdtsClock()
    private val mp3 = MpegClock()

    fun feed(format: RecFormat?, b: ByteArray, off: Int, n: Int) = when (format) {
        RecFormat.AAC -> aac.feed(b, off, n)
        RecFormat.MP3 -> mp3.feed(b, off, n)
        RecFormat.OGG, null -> Unit
    }

    /** Audio bytes per second of audio; null before two seconds of frames and for a format without a clock (Ogg). */
    fun bytesPerSec(): Double? = mp3.bytesPerSec() ?: aac.bytesPerSec()

    /** Another station, stream or connection. */
    fun reset() { aac.reset(); mp3.reset() }
}
