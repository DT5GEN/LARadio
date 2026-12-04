package app.smradio.playback.rec

import java.io.ByteArrayOutputStream

/**
 * A recording must begin with a whole audio frame (Android refuses an AAC file that starts with half a frame): the
 * first bytes are held back until [FrameSync] finds a clean frame start, then everything goes straight through
 * (D-133, moved out of TrackRecorder). Plain Kotlin.
 */
class FrameGate(private val ext: String) {
    private var synced = false
    private val pending = ByteArrayOutputStream()

    /** bytes dropped in front of the first whole frame */
    var skipped = 0
        private set

    fun write(b: ByteArray, off: Int, n: Int, out: (ByteArray, Int, Int) -> Unit) {
        if (synced) { out(b, off, n); return }
        pending.write(b, off, n)
        val buf = pending.toByteArray()
        val at = FrameSync.find(ext, buf, buf.size)
        if (at >= 0) release(buf, at, out)
        else if (buf.size >= FrameSync.GIVE_UP) release(buf, 0, out)
    }

    /** Before closing: whatever is still held back goes out as it is (from a frame start if one is there). */
    fun flush(out: (ByteArray, Int, Int) -> Unit) {
        if (synced) return
        val buf = pending.toByteArray()
        val at = FrameSync.find(ext, buf, buf.size)
        release(buf, if (at > 0) at else 0, out)
    }

    private fun release(buf: ByteArray, at: Int, out: (ByteArray, Int, Int) -> Unit) {
        synced = true
        skipped = at
        out(buf, at, buf.size - at)
        pending.reset()
    }
}
