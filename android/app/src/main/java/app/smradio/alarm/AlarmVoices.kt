package app.smradio.alarm

import android.content.Context
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.RingtoneManager
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import app.smradio.debug.DebugLog
import app.smradio.decodeEntities
import app.smradio.playback.rec.IcyMetadata
import java.nio.ByteBuffer
import kotlin.math.abs

private const val TAG = AlarmStore.TAG

/** When something was heard last: a station may be connected and silent. */
@OptIn(UnstableApi::class)
internal class LoudTap : BaseAudioProcessor() {
    @Volatile private var lastLoud = 0L
    /** the sound comes in a form it cannot look at: then whatever plays counts as heard */
    @Volatile private var blind = true

    fun forget() { lastLoud = 0 }
    fun heard(): Boolean = blind || SystemClock.elapsedRealtime() - lastLoud < SILENT_MS

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        blind = inputAudioFormat.encoding != C.ENCODING_PCM_16BIT
        return if (blind) AudioProcessor.AudioFormat.NOT_SET else inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        // every eighth number is enough to tell sound from silence
        for (i in inputBuffer.position() until inputBuffer.limit() - 1 step 16) if (abs(inputBuffer.getShort(i).toInt()) > QUIET) { lastLoud = SystemClock.elapsedRealtime(); break }
        replaceOutputBuffer(size).put(inputBuffer).flip()
    }

    private companion object {
        const val SILENT_MS = 3_000L
        const val QUIET = 100
    }
}

/** A player of the ring: an alarm for the system, so the volume of the music, the equalizer and other apps do not touch it. */
@OptIn(UnstableApi::class)
internal class AlarmPlayer(context: Context, source: DataSource.Factory?, private val name: String) {
    private val loud = LoudTap()
    var failed = false
        private set
    var onFail: () -> Unit = {}
    var onTitle: (Metadata) -> Unit = {}

    val exo: ExoPlayer = ExoPlayer.Builder(context, object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
            DefaultAudioSink.Builder(context).setEnableFloatOutput(false).setAudioProcessors(arrayOf<AudioProcessor>(loud)).build()
    })
        .setMediaSourceFactory(DefaultMediaSourceFactory(if (source == null) DefaultDataSource.Factory(context) else DefaultDataSource.Factory(context, source)))
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_ALARM).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), /* handleAudioFocus = */ false)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()

    init {
        exo.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                DebugLog.w(TAG, "$name: ${error.errorCodeName} · ${error.cause?.message ?: error.message}")
                failed = true
                onFail()
            }
            override fun onMetadata(metadata: Metadata) = onTitle(metadata)
            override fun onIsPlayingChanged(isPlaying: Boolean) { DebugLog.i(TAG, "$name: ${if (isPlaying) "играет" else "не играет (состояние ${exo.playbackState})"}") }
        })
    }

    val sounds: Boolean get() = exo.isPlaying && loud.heard()
    val ended: Boolean get() = exo.playbackState == Player.STATE_ENDED

    fun open(uri: Uri, loop: Boolean = false) {
        failed = false
        loud.forget()
        exo.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        exo.setMediaItem(MediaItem.fromUri(uri))
        exo.prepare()
        exo.playWhenReady = true
    }

    fun loud(v: Float) { if (exo.volume != v) exo.volume = v }
    fun release() = exo.release()
}

/** The station: its addresses one after another until one of them sounds. */
@OptIn(UnstableApi::class)
internal class RadioVoice(context: Context, private val streams: List<String>, source: DataSource.Factory?, private val station: String, private val onTrack: (String?) -> Unit) {
    private val player = AlarmPlayer(context, source, "радио")
    private var at = 0
    private var since = 0L
    private var again = 0L

    init {
        player.onTitle = ::title
        player.onFail = { again = SystemClock.elapsedRealtime() + 1_000 }
        open()
    }

    val sounds get() = player.sounds

    private fun open() {
        since = SystemClock.elapsedRealtime()
        again = 0
        val url = streams[at++ % streams.size]
        DebugLog.i(TAG, "радио: подключаю $url")
        player.open(Uri.parse(url))
    }

    fun tick(v: Float) {
        player.loud(v)
        val now = SystemClock.elapsedRealtime()
        if (player.sounds) since = now
        else if (player.ended || (again in 1..now) || now - since > STUCK_MS) open()
    }

    private fun title(m: Metadata) {
        var icy: String? = null
        var title: String? = null
        var artist: String? = null
        for (i in 0 until m.length()) when (val e = m.get(i)) {
            is IcyInfo -> icy = e.title
            is TextInformationFrame -> when (e.id) { "TIT2" -> title = e.values.firstOrNull(); "TPE1" -> artist = e.values.firstOrNull() }
        }
        if (icy == null && title == null) return
        onTrack((icy?.let { IcyMetadata.liveTrack(it, station) } ?: IcyMetadata.id3Track(title, artist))?.let(::decodeEntities))
    }

    fun release() = player.release()

    private companion object { const val STUCK_MS = 12_000L }
}

/** The saved recordings, the one the flow asks for. */
internal class SongVoice(context: Context) {
    private val player = AlarmPlayer(context, null, "запись")
    val positionMs: Long get() = player.exo.currentPosition

    fun open(uri: String) = player.open(Uri.parse(uri))
    fun loud(v: Float) = player.loud(v)
    fun release() = player.release()

    fun track(): AlarmFlow.Track = when {
        player.failed -> AlarmFlow.Track.FAILED
        player.ended -> AlarmFlow.Track.ENDED
        player.sounds -> AlarmFlow.Track.SOUNDS
        else -> AlarmFlow.Track.LOADING
    }
}

/**
 * The tune. The own one lies in the memory of the sound system and goes round there, whatever happens to the app's
 * threads; the alarm sound of the phone gives way to it when it does not play.
 */
internal class TuneVoice(context: Context, tune: Alarm.Tune) {
    private var own: AudioTrack? = null
    private var phone: AlarmPlayer? = null
    private val since = SystemClock.elapsedRealtime()
    private var volume = 1f
    private var on = false

    init {
        if (tune == Alarm.Tune.PHONE) phone = runCatching {
            val uri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM) ?: error("звука будильника у телефона нет")
            AlarmPlayer(context, null, "звук телефона").also { it.open(uri, loop = true) }
        }.onFailure { DebugLog.w(TAG, "звук телефона: ${it.message}") }.getOrNull()
        if (phone == null) makeOwn()
    }

    private fun makeOwn() {
        val s = AlarmTune.samples()
        own = AudioTrack.Builder()
            .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(AlarmTune.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(s.size * 2).build().also {
                it.write(s, 0, s.size)
                it.setLoopPoints(0, s.size, -1)
            }
        DebugLog.i(TAG, "мелодия: своя")
    }

    /** null: it is not heard now, and begins anew the next time. */
    fun loud(v: Float?) {
        val p = phone
        if (p != null && (p.failed || (on && !p.exo.isPlaying && SystemClock.elapsedRealtime() - since > 2_000))) {
            DebugLog.w(TAG, "звук телефона не играет — своя мелодия")
            p.release(); phone = null; on = false
            makeOwn()
        }
        volume = v ?: 0f
        phone?.let { it.loud(volume); if (it.exo.playWhenReady != (v != null)) { it.exo.playWhenReady = v != null } }
        own?.let { t ->
            t.setVolume(volume)
            if (v != null && t.playState != AudioTrack.PLAYSTATE_PLAYING) t.play()
            if (v == null && t.playState == AudioTrack.PLAYSTATE_PLAYING) { t.pause(); t.setPlaybackHeadPosition(0) }
        }
        if (on != (v != null)) { on = v != null; DebugLog.i(TAG, if (on) "мелодия звучит" else "мелодия ушла") }
    }

    fun release() { phone?.release(); own?.release(); phone = null; own = null }
}
