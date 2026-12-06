package app.smradio.playback.rec

import java.io.OutputStream

/** The song being written into a file now ([TrackRecorder]); its bytes are only touched under the recorder's lock. */
internal class ActiveTake(
    val out: OutputStream,
    val title: String?,
    val partial: Boolean,
    val kind: RecPress.Kind,
    val startedAt: Long,
    val meta: RecMeta?,
    /** returns (file name, uri) when kept */
    val close: (keep: Boolean) -> Pair<String, String>?,
    val ext: String,
    /** the ICY title heard when the recording started (the file title can be "Запись с 21:05") */
    val song: String? = title,
) {
    var bytes = 0L
    /** the song's length from the lyrics database: past it (and a margin) without a new title, the song is over */
    @Volatile var expectedMs: Long? = null
    private val gate = FrameGate(ext)
    /** bytes dropped in front of the first whole audio frame */
    val skipped: Int get() = gate.skipped

    /** The first bytes are held back until a clean frame start is found, so the file begins with a whole frame. */
    fun write(b: ByteArray, off: Int, n: Int) = gate.write(b, off, n, ::emit)

    /** Called before closing: whatever is still held back goes to the file as it is. */
    fun flushPending() = gate.flush(::emit)

    private fun emit(b: ByteArray, off: Int, n: Int) {
        out.write(b, off, n)
        bytes += n
    }
}
