package app.smradio.clip

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import app.smradio.playback.OwnSound
import kotlin.math.min

/** Plays a piece of a song. */
interface ClipEar {
    /** From the beginning; [onEnd] comes from another thread when it is over by itself. */
    fun play(pcm: Pcm, onEnd: () -> Unit)
    fun stop()
    /** how much of it has been heard */
    val heardMs: Long
}

internal class PcmPlayer : ClipEar {
    @Volatile private var track: AudioTrack? = null
    @Volatile private var turn = 0

    override fun play(pcm: Pcm, onEnd: () -> Unit) {
        stop()
        val mine = ++turn
        val room = AudioTrack.getMinBufferSize(pcm.rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT) * 2
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(pcm.rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(room).setTransferMode(AudioTrack.MODE_STREAM).build()
        OwnSound.active = true
        track = t
        t.play()
        Thread({
            var at = 0
            try {
                while (turn == mine && at < pcm.samples.size) {
                    val n = t.write(pcm.samples, at, min(4_096, pcm.samples.size - at))
                    if (n <= 0) break
                    at += n
                }
                if (turn == mine) t.stop()
                while (turn == mine && t.playbackHeadPosition < pcm.frames && t.playState != AudioTrack.PLAYSTATE_PAUSED) { val before = t.playbackHeadPosition; Thread.sleep(40); if (t.playbackHeadPosition == before) break }
            } catch (_: IllegalStateException) {
                // stopped and let go meanwhile
            }
            if (turn == mine) { stop(); onEnd() }
        }, "clip-sound").start()
    }

    override fun stop() {
        turn++
        val t = track ?: return
        track = null
        try { t.pause(); t.flush() } catch (_: IllegalStateException) {}
        t.release()
        OwnSound.active = false
    }

    override val heardMs: Long get() = try { track?.let { it.playbackHeadPosition * 1000L / it.sampleRate } ?: 0 } catch (_: IllegalStateException) { 0 }

    /** Which frame is heard at which moment (System.nanoTime), with all that lies between; false: not known yet. */
    fun moment(into: AudioTimestamp): Boolean = try { track?.getTimestamp(into) == true } catch (_: IllegalStateException) { false }
}
