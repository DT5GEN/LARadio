package app.smradio.playback.rec

import java.io.ByteArrayOutputStream
import kotlin.math.min

/**
 * Splits an ICY stream into audio and metadata blocks (D-133, moved out of TrackRecorder): every [metaint] bytes of
 * audio comes one length byte (×16) and that many bytes of text ("StreamTitle='…';"). Works across reads of any
 * size. A receiver that fails loses only its own piece: the rest is still counted and handed out, and [feed] throws
 * at the end. A place lost once would never be found again, and sound would be cut out every [metaint] bytes (22.12).
 */
class IcyDemux(metaint: Int) {
    private var metaint = metaint
    private var phase = AUDIO
    private var audioLeft = metaint
    private var metaLeft = 0
    private val metaBuf = ByteArrayOutputStream()

    /** A new connection: start counting again ([metaint] 0 = no metadata, everything is audio). */
    fun reset(metaint: Int) {
        this.metaint = metaint
        phase = AUDIO
        audioLeft = metaint
        metaLeft = 0
        metaBuf.reset()
    }

    /**
     * Feeds b[off, off + n). [audio] gets the audio parts; [meta] gets each whole metadata block and returns false to
     * stop right after it (the rest of this read is not looked at). Returns false when [meta] stopped it.
     */
    fun feed(b: ByteArray, off: Int, n: Int, audio: (ByteArray, Int, Int) -> Unit, meta: (ByteArray) -> Boolean): Boolean {
        var i = off
        val end = off + n
        var failure: Throwable? = null
        while (i < end) {
            if (metaint <= 0) {
                audio(b, i, end - i)
                return true
            }
            when (phase) {
                AUDIO -> {
                    val from = i
                    val take = min(end - i, audioLeft)
                    i += take
                    audioLeft -= take
                    if (audioLeft == 0) phase = LENGTH
                    try { audio(b, from, take) } catch (t: Throwable) { failure = failure ?: t }
                }
                LENGTH -> {
                    metaLeft = (b[i].toInt() and 0xFF) * 16
                    i++
                    if (metaLeft == 0) { phase = AUDIO; audioLeft = metaint } else { phase = META; metaBuf.reset() }
                }
                else -> {
                    val take = min(end - i, metaLeft)
                    metaBuf.write(b, i, take)
                    i += take
                    metaLeft -= take
                    if (metaLeft == 0) {
                        phase = AUDIO
                        audioLeft = metaint
                        val more = try { meta(metaBuf.toByteArray()) } catch (t: Throwable) { failure = failure ?: t; true }
                        if (!more) return false
                    }
                }
            }
        }
        failure?.let { throw it }
        return true
    }

    private companion object {
        const val AUDIO = 0
        const val LENGTH = 1
        const val META = 2
    }
}
