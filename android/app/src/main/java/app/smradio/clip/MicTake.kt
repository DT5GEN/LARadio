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
import java.io.IOException
import java.nio.Buffer
import java.nio.ShortBuffer

/** What the microphone has taken: one channel, in the air from [firstNanos] to [lastNanos] of System.nanoTime. */
class Said(val samples: ShortBuffer, val firstNanos: Long, val lastNanos: Long)

/** The microphone while a video is filmed. */
interface ClipMic {
    val allowed: Boolean
    /** For [mostMs] at most. */
    fun start(mostMs: Long)
    /** Null: nothing was taken. */
    fun stop(): Said?
}

internal class MicTake(private val context: Context, private val room: SoundRoom) : ClipMic {
    @Volatile private var on = false
    private var thread: Thread? = null
    private var said: Said? = null

    override val allowed: Boolean get() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")   // checked just below
    override fun start(mostMs: Long) {
        stop()
        if (!allowed) return
        val rate = PcmReader.RATE
        val all = try { room.take((rate * mostMs / 1000).toInt()) } catch (e: IOException) { return DebugLog.w(ClipMaker.TAG, "голос некуда писать: ${e.message}") }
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
            val bite = ShortArray(rate / 50)
            var n = 0
            val stamp = AudioTimestamp()
            /** where the sample 0 and the end would be by the clock of the microphone: at first, and the last word */
            var early: Pair<Long, Long>? = null
            var last: Pair<Long, Long>? = null
            try {
                while (on && n < all.capacity()) {
                    val r = rec.read(bite, 0, minOf(bite.size, all.capacity() - n))
                    if (r <= 0) break
                    all.lay(n, bite, r)
                    n += r
                    if (rec.getTimestamp(stamp, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS) {
                        last = stamp.framePosition to stamp.nanoTime
                        // the clock of the microphone settles after a moment
                        if (early == null && n > rate) early = last
                    }
                }
            } finally {
                try { rec.stop() } catch (_: IllegalStateException) {}
                rec.release()
                OwnMic.active = false
            }
            if (n > 0) {
                (all as Buffer).limit(n)
                val a = early
                val b = last
                // over a few seconds the trembling of the clock would be taken for its pace
                val each = if (a != null && b != null && b.first - a.first > rate * 10L) (b.second - a.second).toDouble() / (b.first - a.first) else 1e9 / rate
                val first = if (b == null) System.nanoTime() - n * 1_000_000_000L / rate else b.second - (b.first * each).toLong()
                said = Said(all, first, first + (n * each).toLong())
            }
        }, "clip-mic").apply { start() }
    }

    override fun stop(): Said? {
        on = false
        thread?.join(1_000)
        thread = null
        return said.also { said = null }
    }
}
