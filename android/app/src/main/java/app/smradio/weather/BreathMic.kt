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
 * each frame only answers "is this a breath" ([BreathSignal]). The voice-call source switches on the phone's echo
 * canceller, so the radio from the speaker is mostly not heard.
 */
object BreathMic {
    @SuppressLint("MissingPermission")   // checked just below
    suspend fun listen(context: Context, ms: Long, onFrame: (Boolean) -> Unit) = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return@withContext
        val rate = BreathSignal.RATE
        val n = BreathSignal.FRAME
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, n * 4))
        } catch (e: Exception) {
            DebugLog.w("Breath", "микрофон не открылся: ${e.message}")
            return@withContext
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); DebugLog.w("Breath", "микрофон не готов"); return@withContext }
        val buf = ShortArray(n)
        var frames = 0
        var breaths = 0
        try {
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
                val breath = BreathSignal.isBreath(buf)
                frames++
                if (breath) breaths++
                // every half second: the level and flatness, to tune the thresholds from the log
                if (frames % 16 == 0) DebugLog.i("Breath", "уровень %.1f дБ, плоскость %.2f, выдох=%s".format(BreathSignal.db(buf), BreathSignal.flatness(buf), breath))
                onFrame(breath)
            }
        } finally {
            try { rec.stop() } catch (_: Exception) {}
            rec.release()
            DebugLog.i("Breath", "слушала ${frames * n * 1000L / rate} мс, выдох в $breaths кадрах из $frames")
        }
    }
}
