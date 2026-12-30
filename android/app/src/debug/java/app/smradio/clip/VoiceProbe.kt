package app.smradio.clip

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import app.smradio.App
import app.smradio.debug.DebugLog
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.log10

/**
 * Only in the debug app, only for adb (D-251): plays a piece of a recording aloud, listens to it and tells how much of
 * the song is left after [CleanVoice]. Extras: song (a part of its name), from (s), seconds, source (raw, voice, camera),
 * level (0..1), name (of the files in Android/data/app.smradio/files/aec).
 */
class VoiceProbe : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as App
        val name = intent.getStringExtra("name") ?: "probe"
        val song = intent.getStringExtra("song").orEmpty()
        val seconds = intent.getIntExtra("seconds", 30)
        val level = intent.getFloatExtra("level", 1f)
        val source = when (intent.getStringExtra("source")) { "raw" -> MediaRecorder.AudioSource.UNPROCESSED; "voice" -> MediaRecorder.AudioSource.VOICE_RECOGNITION; else -> MediaRecorder.AudioSource.CAMCORDER }
        thread(name = "voice-probe") {
            try {
                val rec = app.container.recording.store.items.value.first { song in it.fileName }
                val room = DiskRoom(app.container.clip.files)
                val piece = app.container.clip.works.piece(rec, ClipRange(intent.getIntExtra("from", 30) * 1000L, seconds * 1000L)) { true } ?: error("no song")
                val rate = piece.rate
                val lead = FilmViewModel.LEAD_MS
                val played = room.take(piece.frames + rate * 2)
                // headphones may stay connected
                val aloud = app.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS).first { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                val player = PcmPlayer(app, aloud) { true }
                val mic = MicTake(app, room) { source }
                var softer = 0
                mic.start(seconds * 1000L + 5_000, raw = source != MediaRecorder.AudioSource.CAMCORDER) { softer++; player.softer() }
                var over = false
                player.play(piece, null, lead, { level }, played) { over = true }
                if (FilmViewModel.loud(app)) player.softer()
                while (!over) Thread.sleep(50)
                val said = mic.stop() ?: error("no microphone")
                val first = player.songUs(said.firstNanos) ?: error("no clock")
                val last = player.songUs(said.lastNanos) ?: error("no clock")
                val size = said.samples.limit()
                val guess = -(first / 1e6 + lead / 1e3) * rate
                val began = System.nanoTime()
                val clean = CleanVoice.of(played, said.samples, rate, guess, room)!!
                val took = (System.nanoTime() - began) / 1_000_000
                var top = 0; var edge = 0
                for (i in 0 until size) { val v = abs(said.samples.get(i).toInt()); if (v > top) top = v; if (v > 32_000) edge++ }
                val p = clean.paced
                val androidPpm = ((last - first) * rate / 1e6 / size - 1) * -1e6
                // the song has certainly begun and is not over yet
                val a = (guess + rate * (lead / 1000.0 + 2)).toInt().coerceIn(0, size); val b = (a + rate * (seconds - 4)).coerceAtMost(size)
                val less = 10 * log10(power(said.samples, a, b) / power(clean.samples, a, b))
                DebugLog.i(ClipMaker.TAG, "замер $name «${rec.title.take(30)}»: источник ${intent.getStringExtra("source")}, песня слабее на %.1f дБ (сама считает %.1f), в микрофоне %.1f дБ, пик $top, у предела $edge, тише $softer раз; ход %.2f млн⁻¹ (Android %.2f), сдвиг %.1f (Android %.1f), окон ${p?.used}/${p?.of}, расчёт $took мс на ${size / rate} с".format(
                    less, clean.lessDb, 10 * log10(power(said.samples, a, b)) - 90.3, (p?.pace ?: 0.0) * 1e6, androidPpm, p?.delay ?: 0.0, guess))
                val dir = File(app.getExternalFilesDir(null), "aec").apply { mkdirs() }
                wav(File(dir, "$name-played.wav"), played, piece.frames + rate * lead / 1000, rate)
                wav(File(dir, "$name-before.wav"), said.samples, size, rate)
                wav(File(dir, "$name-after.wav"), clean.samples, size, rate)
                DebugLog.i(ClipMaker.TAG, "замер $name записан")
            } catch (e: Exception) {
                DebugLog.w(ClipMaker.TAG, "замер $name не вышел: $e")
            }
        }
    }

    private fun power(of: ShortBuffer, from: Int, until: Int): Double { var s = 0.0; for (i in from until until) { val v = of.get(i).toDouble(); s += v * v }; return s / (until - from) + 1e-3 }

    private fun wav(file: File, sound: ShortBuffer, count: Int, rate: Int) = RandomAccessFile(file, "rw").use { f ->
        f.setLength(0)
        val b = ByteBuffer.allocate(44 + count * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + count * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(count * 2)
        for (i in 0 until count) b.putShort(sound.get(i))
        f.write(b.array())
    }
}
