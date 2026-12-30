package app.smradio.clip

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.SystemClock
import app.smradio.playback.OwnSound
import java.nio.ShortBuffer
import kotlin.math.min

/** Plays a piece of a song. */
interface ClipEar {
    /** From the beginning; [onEnd] comes from another thread when it is over by itself or another app has taken the sound. */
    fun play(pcm: Pcm, onEnd: () -> Unit) = play(pcm, null, 0, { 1f }, null, onEnd)

    /**
     * The song with a slider that is moved while it plays, [voice] over it as it is. [level] is asked for a place of the
     * song, in milliseconds; [leadMs]: so much silence before it. [keep]: what is really played is written there from the
     * silence on, one channel, and both loudspeakers play the same: so there is one way to the microphone.
     */
    fun play(song: Pcm, voice: Pcm?, leadMs: Int, level: (Long) -> Float, keep: ShortBuffer?, onEnd: () -> Unit)
    fun stop()
    /** Another app has taken the sound: it must not be played around. */
    val taken: Boolean get() = false
    /** It goes on with its clock, but nobody hears it: the song is in the video, the room stays quiet. */
    var muted: Boolean
    /** The microphone is about to be drowned in it. */
    fun softer() = Unit
    /** how much of it has been heard; less than 0: still the silence before it */
    val heardMs: Long
    /** Which place of the song was heard at the moment [nanos] of System.nanoTime, also after it is over: the last word of the voice is laid by it. Null: not known. */
    fun songUs(nanos: Long): Long?
}

/** [out]: not where the phone would play it by itself. [focus] false: a song is being recorded from the air, the radio must not lose the sound. */
internal class PcmPlayer(context: Context, private val out: AudioDeviceInfo? = null, private val focus: () -> Boolean) : ClipEar {
    private class Playing(val track: AudioTrack, val clock: FilmClock, val leadMs: Int)

    private val audio = context.getSystemService(AudioManager::class.java)
    @Volatile private var now: Playing? = null
    /** of what plays or has played last */
    private var clock: FilmClock? = null
    @Volatile private var turn = 0
    private var asked: AudioFocusRequest? = null
    @Volatile override var taken = false
        private set
    private val stamp = AudioTimestamp()
    @Volatile private var down = 1f
    /** 1: without the highs */
    @Volatile private var dull = 0f
    override var muted = false
        @Synchronized set(value) { field = value; try { now?.track?.setVolume(if (value) 0f else 1f) } catch (_: IllegalStateException) {} }

    /**
     * It is the highs of the loudspeaker that drown the microphone beside it, and a phone may bring up by itself what is
     * played softer: so they go first. The video has the song from the file, with all of them.
     */
    override fun softer() { if (dull < 1) dull = 1f else down = (down * 0.8f).coerceAtLeast(0.3f) }


    override fun play(song: Pcm, voice: Pcm?, leadMs: Int, level: (Long) -> Float, keep: ShortBuffer?, onEnd: () -> Unit) {
        stop()
        val mine = ++turn
        taken = false
        down = 1f
        dull = 0f
        val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        if (focus()) asked = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(sound)
            .setOnAudioFocusChangeListener { if (it < 0 && it != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK && turn == mine) { taken = true; stop(); onEnd() } }
            .build().also(audio::requestAudioFocus)
        val room = AudioTrack.getMinBufferSize(song.rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT) * 2
        val t = AudioTrack.Builder().setAudioAttributes(sound)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(song.rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(room).setTransferMode(AudioTrack.MODE_STREAM).build()
        out?.let(t::setPreferredDevice)
        OwnSound.active = true
        now = Playing(t, FilmClock(song.rate, leadMs.toLong()).also { clock = it }, leadMs)
        if (muted) t.setVolume(0f)
        t.play()
        Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
            val lead = song.rate * leadMs / 1000
            val piece = ShortArray(CHUNK * 2)
            val said = ShortArray(CHUNK * 2)
            val one = ShortArray(CHUNK)
            val glide = ClipMix.Glide(song.rate, level(0))
            val soft = 1 - kotlin.math.exp(-2 * Math.PI.toFloat() * HIGHS_HZ / song.rate)
            var once = 0f
            var twice = 0f
            var off = 0f
            var at = -lead
            val end = song.frames + song.rate * TAIL_MS / 1000
            try {
                while (turn == mine && at < end) {
                    val n = min(CHUNK, end - at)
                    glide.to(level(at.coerceAtLeast(0) * 1000L / song.rate) * down)
                    song.read(at, piece, n)
                    voice?.read(at, said, n)
                    for (f in 0 until n) {
                        val g = glide.next()
                        if (keep != null) {
                            val both = (piece[f * 2] + piece[f * 2 + 1]) / 2f
                            once += (both - once) * soft
                            twice += (once - twice) * soft
                            off += (dull - off) * GLIDE
                            val out = (both + (twice - both) * off).toInt().toShort()
                            piece[f * 2] = out; piece[f * 2 + 1] = out
                        }
                        for (ch in 0..1) {
                            val i = f * 2 + ch
                            piece[i] = (piece[i] * g + said[i]).toInt().coerceIn(-32_768, 32_767).toShort()
                        }
                    }
                    if (keep != null) { for (f in 0 until n) one[f] = piece[f * 2]; keep.lay(at + lead, one, min(n, keep.limit() - at - lead).coerceAtLeast(0)) }
                    if (t.write(piece, 0, n * 2) <= 0) break
                    at += n
                }
                // the silent tail behind the song keeps the player going until the song has really been heard
                val until = SystemClock.elapsedRealtime() + TAIL_MS * 3
                while (turn == mine && heardMs < song.ms && SystemClock.elapsedRealtime() < until) Thread.sleep(10)
            } catch (_: IllegalStateException) {
                // stopped and let go meanwhile
            }
            if (turn == mine) { stop(); onEnd() }
        }, "clip-sound").start()
    }

    @Synchronized
    override fun stop() {
        turn++
        val p = now ?: return
        now = null
        try { p.track.pause(); p.track.flush() } catch (_: IllegalStateException) {}
        p.track.release()
        asked?.let(audio::abandonAudioFocusRequest)
        asked = null
        OwnSound.active = false
    }

    override val heardMs: Long get() = if (now == null) 0 else songUs(System.nanoTime())?.let { it / 1000 } ?: now?.let { try { it.track.playbackHeadPosition * 1000L / it.track.sampleRate - it.leadMs } catch (_: IllegalStateException) { 0 } } ?: 0

    @Synchronized
    override fun songUs(nanos: Long): Long? {
        now?.let { p ->
            try {
                if (p.track.getTimestamp(stamp) && stamp.framePosition > 0) p.clock.heard(stamp.framePosition, stamp.nanoTime)
            } catch (_: IllegalStateException) {
                // let go in this very moment: what it said before still holds
            }
        }
        return clock?.songUs(nanos)
    }

    private companion object {
        const val CHUNK = 441
        const val TAIL_MS = 400
        const val HIGHS_HZ = 3_000f
        /** in some 20 ms, without a click */
        const val GLIDE = 0.001f
    }
}
