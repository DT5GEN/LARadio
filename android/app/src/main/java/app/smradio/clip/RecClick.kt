package app.smradio.clip

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import app.smradio.debug.DebugLog
import java.util.Random
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** The key REC of a tape recorder: a short quiet click, by the way the song goes. A phone that is silent stays silent. */
internal class RecClick(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)

    fun play() {
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        try {
            val t = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(sound.size * 2).build()
            t.write(sound, 0, sound.size)
            t.play()
            Handler(Looper.getMainLooper()).postDelayed(t::release, 500)
        } catch (e: Exception) {
            DebugLog.w(ClipMaker.TAG, "щелчок не прозвучал: ${e.message}")
        }
    }

    companion object {
        private const val RATE = 44_100
        /** two pieces of plastic: the key goes down and catches */
        internal val sound: ShortArray = Random(3).let { noise ->
            ShortArray(RATE * 45 / 1000) { i ->
                fun knock(from: Int, tone: Double): Double {
                    val s = (i - from).toDouble() / RATE
                    return if (s < 0) 0.0 else exp(-s * 420) * (0.5 * noise.nextGaussian().coerceIn(-1.0, 1.0) + 0.5 * sin(2 * PI * tone * s))
                }
                ((knock(0, 900.0) * 0.6 + knock(RATE * 18 / 1000, 1_700.0)) * 7_000).toInt().toShort()
            }
        }
    }
}
