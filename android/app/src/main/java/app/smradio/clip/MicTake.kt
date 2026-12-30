package app.smradio.clip

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import app.smradio.debug.DebugLog
import app.smradio.playback.OwnMic

/** What the microphone has taken: one channel, the first sample was in the air at [firstNanos] of System.nanoTime. */
class Said(val samples: ShortArray, val firstNanos: Long)

/** The microphone while a video is filmed. */
interface ClipMic {
    val allowed: Boolean
    fun start()
    /** Null: nothing was taken. */
    fun stop(): Said?
}

internal class MicTake(private val context: Context) : ClipMic {
    @Volatile private var on = false
    private var thread: Thread? = null
    private var said: Said? = null

    override val allowed: Boolean get() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")   // checked just below
    override fun start() {
        stop()
        if (!allowed) return
        val rate = PcmReader.RATE
        val rec = try {
            AudioRecord(MediaRecorder.AudioSource.CAMCORDER, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT) * 4, rate / 2))
        } catch (e: Exception) {
            return DebugLog.w(ClipMaker.TAG, "микрофон не открылся: ${e.message}")
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return DebugLog.w(ClipMaker.TAG, "микрофон не готов") }
        said = null
        on = true
        OwnMic.active = true
        rec.startRecording()
        thread = Thread({
            var all = ShortArray(rate * 70)
            var n = 0
            val stamp = AudioTimestamp()
            var first: Long? = null
            try {
                while (on && n < all.size) {
                    val r = rec.read(all, n, minOf(rate / 50, all.size - n))
                    if (r <= 0) break
                    n += r
                    // the clock of the microphone settles after a moment: the last word counts
                    if (rec.getTimestamp(stamp, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS) first = stamp.nanoTime - stamp.framePosition * 1_000_000_000 / rate
                }
            } finally {
                try { rec.stop() } catch (_: IllegalStateException) {}
                rec.release()
                OwnMic.active = false
            }
            all = all.copyOf(n)
            if (n > 0) said = Said(all, first ?: (System.nanoTime() - n * 1_000_000_000L / rate))
        }, "clip-mic").apply { start() }
    }

    override fun stop(): Said? {
        on = false
        thread?.join(1_000)
        thread = null
        return said.also { said = null }
    }
}
