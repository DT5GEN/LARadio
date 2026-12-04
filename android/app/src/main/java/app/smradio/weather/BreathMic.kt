package app.smradio.weather

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import app.smradio.debug.DebugLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * The microphone for "breathe on the glass": listens for at most a few seconds when asked, nothing is kept or sent —
 * each frame only answers "is this a breath" ([BreathSignal]). The raw microphone ("unprocessed" where the phone
 * has it, else the plain one): the voice-call source has a noise suppressor that silenced exactly the breath (the
 * log showed whole frames of digital silence while the user was breathing).
 */
class BreathMic(private val context: Context) : BreathListener {
    @SuppressLint("MissingPermission")   // checked just below
    override suspend fun listen(ms: Long, onFrame: (Boolean) -> Unit): Unit = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return@withContext
        val rate = BreathSignal.RATE
        val n = BreathSignal.FRAME
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            val raw = am.getProperty(android.media.AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
            AudioRecord(if (raw) MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, n * 4))
        } catch (e: Exception) {
            DebugLog.w("Breath", "микрофон не открылся: ${e.message}")
            return@withContext
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); DebugLog.w("Breath", "микрофон не готов"); return@withContext }
        val buf = ShortArray(n)
        var frames = 0
        var breaths = 0
        try {
            app.smradio.playback.OwnMic.active = true
            rec.startRecording()
            val end = SystemClock.uptimeMillis() + ms
            while (isActive && SystemClock.uptimeMillis() < end) {
                var got = 0
                while (got < n) {
                    val r = rec.read(buf, got, n - got)
                    if (r <= 0) break
                    got += r
                }
                if (got < n) break
                val m = BreathSignal.measure(buf)
                val breath = m.breath
                frames++
                if (breath) breaths++
                // every half second: the level and flatness, to tune the thresholds from the log
                if (frames % 8 == 0 || (breath && breaths % 8 == 1)) {
                    DebugLog.i("Breath", "уровень %.1f дБ, плоскость %.2f, низы %.2f (плоскость низов %.2f), выдох=%s".format(m.db, m.flatness, m.lowShare, m.lowFlatness, breath))
                }
                onFrame(breath)
            }
        } finally {
            try { rec.stop() } catch (_: Exception) {}
            rec.release()
            app.smradio.playback.OwnMic.active = false
            DebugLog.i("Breath", "слушала ${frames * n * 1000L / rate} мс, выдох в $breaths кадрах из $frames")
        }
    }
}
