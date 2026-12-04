package app.smradio.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.AudioRecordingConfiguration
import android.os.Handler
import android.os.SystemClock
import app.smradio.debug.DebugLog

/**
 * Notices another app playing sound that did not ask for audio focus (Android then tells the radio nothing) and
 * applies [OtherAudio]: the system lists every active player (other apps' entries are anonymous, but they are
 * there); more media players than the radio's own one means someone else plays. Changes settle for [SETTLE_MS]
 * first, so the radio's own track switching does not count. The mode is read from [mode] each time (hidden menu).
 */
class OtherAudioWatcher(
    context: Context,
    private val handler: Handler,
    private val mode: () -> OtherAudio.Mode,
    private val player: Target,
) {
    /** what the watcher may do with the player */
    interface Target {
        val isPlaying: Boolean
        fun setVolume(v: Float)
        fun pause()
        fun play()
    }

    private val audio = context.getSystemService(AudioManager::class.java)
    private val logic = OtherAudio()
    private var lastOthers = false

    private val check = Runnable { evaluate() }

    private val callback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            handler.removeCallbacks(check)
            handler.postDelayed(check, SETTLE_MS)
        }
    }

    private var lastRecording = false
    private val checkMic = Runnable { evaluateMic() }

    /** another app starts or stops recording (a voice message): acts almost at once, the message starts at once */
    private val micCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            handler.removeCallbacks(checkMic)
            handler.postDelayed(checkMic, MIC_SETTLE_MS)
        }
    }

    fun start() {
        try {
            audio.registerAudioPlaybackCallback(callback, handler)
        } catch (t: Throwable) {
            DebugLog.w("Audio", "не удалось следить за чужим звуком: ${t.message}")
        }
        try {
            audio.registerAudioRecordingCallback(micCallback, handler)
        } catch (t: Throwable) {
            DebugLog.w("Audio", "не удалось следить за чужим микрофоном: ${t.message}")
        }
    }

    private fun evaluateMic() {
        val count = try { audio.activeRecordingConfigurations.size } catch (_: Throwable) { return }
        val recording = count - (if (OwnMic.active) 1 else 0) > 0
        if (recording != lastRecording) DebugLog.i("Audio", if (recording) "другое приложение записывает с микрофона (записей: $count)" else "чужая запись с микрофона закончилась")
        lastRecording = recording
        when (logic.onRecording(mode(), recording, player.isPlaying, SystemClock.elapsedRealtime())) {
            OtherAudio.Action.PAUSE -> { DebugLog.i("Audio", "пауза: идёт запись с микрофона (голосовое сообщение)"); player.pause() }
            OtherAudio.Action.RESUME -> { DebugLog.i("Audio", "запись с микрофона закончилась — радио снова играет"); player.play() }
            else -> Unit
        }
    }

    /**
     * The player paused itself because another app took the audio focus for good (a voice message). [wasPlaying]:
     * the radio was playing right before — a radio the listener had paused stays paused.
     */
    fun focusLost(wasPlaying: Boolean) {
        logic.onFocusLost(mode(), wasPlaying, SystemClock.elapsedRealtime())
        if (wasPlaying) DebugLog.i("Audio", "фокус забрало другое приложение — радио продолжит, когда его звук закончится")
    }

    fun stop() {
        handler.removeCallbacks(check)
        handler.removeCallbacks(checkMic)
        try { audio.unregisterAudioPlaybackCallback(callback) } catch (_: Throwable) {}
        try { audio.unregisterAudioRecordingCallback(micCallback) } catch (_: Throwable) {}
    }

    private fun evaluate() {
        val media = try {
            audio.activePlaybackConfigurations.count { it.audioAttributes.usage.let { u -> u == AudioAttributes.USAGE_MEDIA || u == AudioAttributes.USAGE_GAME || u == AudioAttributes.USAGE_UNKNOWN } }
        } catch (_: Throwable) {
            return
        }
        val playing = player.isPlaying
        val others = media - (if (playing) 1 else 0) > 0
        if (others != lastOthers) DebugLog.i("Audio", if (others) "другое приложение играет звук (активных плееров: $media)" else "чужой звук закончился")
        lastOthers = others
        val m = mode()
        when (logic.onChange(m, others, playing, SystemClock.elapsedRealtime())) {
            OtherAudio.Action.DUCK -> { DebugLog.i("Audio", "приглушаю радио до ${(m.volume * 100).toInt()} %"); player.setVolume(m.volume) }
            OtherAudio.Action.RESTORE -> { DebugLog.i("Audio", "громкость радио — обратно"); player.setVolume(1f) }
            OtherAudio.Action.PAUSE -> { DebugLog.i("Audio", "пауза: играет другое приложение"); player.pause() }
            OtherAudio.Action.RESUME -> { DebugLog.i("Audio", "чужой звук закончился — радио снова играет"); player.play() }
            OtherAudio.Action.NONE -> Unit
        }
    }

    companion object {
        const val SETTLE_MS = 800L
        const val MIC_SETTLE_MS = 200L
    }
}
