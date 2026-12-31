package app.smradio.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.smradio.debug.DebugLog
import java.util.Random
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** What a dial is heard by; [stop]: it stands now. */
internal fun interface DialVoice { fun click(stop: Boolean) }

/** Which click comes next; [quiet] is asked again when the dial has rested a while. */
internal class DialClickChoice(private val quiet: () -> Boolean, private val now: () -> Long) {
    private var askedMs: Long? = null
    private var silent = true
    private var last = 0

    /** The number in [sounds]; null: the phone is to be silent. */
    fun next(stop: Boolean): Int? {
        val ms = now()
        if (askedMs.let { it == null || ms - it > ASK_MS }) silent = quiet()
        askedMs = ms
        if (silent) return null
        if (stop) return TICKS
        last = (last + 1) % TICKS
        return last
    }

    companion object {
        const val RATE = 48_000
        /** ticks that differ a little; after them comes the one of standing still */
        const val TICKS = 3
        private const val ASK_MS = 400L

        /** The knob of an old receiver: a dry short tick, a lower and fuller one when it stands. */
        val sounds: List<ShortArray> = List(TICKS + 1) { n ->
            val stop = n == TICKS
            val noise = Random(11L + n)
            val tone = if (stop) 620.0 else 2_100.0 + 170 * n
            val fades = if (stop) 210.0 else 620.0
            ShortArray(RATE * (if (stop) 36 else 14) / 1000) { i ->
                val s = i.toDouble() / RATE
                val rough = noise.nextGaussian().coerceIn(-1.0, 1.0) * exp(-s * 1_500)
                val body = sin(2 * PI * tone * s) * exp(-s * fades)
                // it begins within a third of a millisecond: at once, and without a crack
                (min(1.0, i / 16.0) * (0.3 * rough + 0.7 * body) * (if (stop) 4_600 else 3_800)).toInt().toShort()
            }
        }
    }
}

/**
 * The clicks of the dial of the looks (D-262), by the way the song goes and quieter than it. The tracks are made once and played
 * again and again; they ask for no audio focus. Silent when the phone is, and while a microphone is on.
 */
internal class DialSound(context: Context) : DialVoice {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val choice = DialClickChoice({ audio.ringerMode != AudioManager.RINGER_MODE_NORMAL || audio.activeRecordingConfigurations.isNotEmpty() }, SystemClock::uptimeMillis)
    private val hand = Executors.newSingleThreadScheduledExecutor { Thread(it, "dial-sound") }
    private var tracks: List<AudioTrack> = emptyList()
    private var clicks = 0

    init { on { tracks = DialClickChoice.sounds.map(::track) } }

    override fun click(stop: Boolean) = on {
        val t = tracks.getOrNull(choice.next(stop) ?: return@on) ?: return@on
        if (t.playState != AudioTrack.PLAYSTATE_STOPPED) t.stop()
        t.reloadStaticData()
        t.play()
        // a sound that is over counts as one that plays until it is stopped
        val n = ++clicks
        hand.schedule({ if (n == clicks) try { tracks.filter { it.playState != AudioTrack.PLAYSTATE_STOPPED }.forEach(AudioTrack::stop) } catch (_: IllegalStateException) {} }, OVER_MS, TimeUnit.MILLISECONDS)
    }

    private companion object { const val OVER_MS = 300L }

    fun release() { on { tracks.forEach(AudioTrack::release); tracks = emptyList() }; hand.shutdown() }

    private fun track(sound: ShortArray) = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .setAudioFormat(AudioFormat.Builder().setSampleRate(DialClickChoice.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
        .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(sound.size * 2).build().also { it.write(sound, 0, sound.size) }

    private fun on(what: () -> Unit) {
        if (!hand.isShutdown) hand.execute { try { what() } catch (e: Exception) { DebugLog.w("UI", "щелчок крутилки не прозвучал: ${e.message}") } }
    }
}

@Composable
internal fun rememberDialSound(): DialVoice {
    val context = LocalContext.current
    val sound = remember { DialSound(context.applicationContext) }
    DisposableEffect(sound) { onDispose(sound::release) }
    return sound
}
