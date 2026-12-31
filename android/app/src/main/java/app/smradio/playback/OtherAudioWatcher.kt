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
 * there, with the kind of their sound); more media players than the radio's own one means someone else plays. Changes settle for [SETTLE_MS]
 * first, so the radio's own track switching does not count. The mode is read from [mode] each time (hidden menu).
 */
class OtherAudioWatcher(
    context: Context,
    private val handler: Handler,
    private val mode: () -> OtherAudio.Mode,
    private val player: Target,
    /** come back after music and YouTube too; read each time, like the mode */
    private val afterMusic: () -> Boolean = { true },
) {
    /** what the watcher may do with the player */
    interface Target {
        val isPlaying: Boolean
        /** it sounds or is about to: loads, reconnects ([OtherAudio.wantsToPlay]) */
        val wantsToPlay: Boolean
        fun setVolume(v: Float)
        fun pause()
        fun play()
    }

    private val audio = context.getSystemService(AudioManager::class.java)
    private val logic = OtherAudio()
    private var lastOthers = 0
    /** the watcher itself starts the radio: not the listener's press */
    private var resuming = false

    private val check = Runnable { evaluate() }

    private val callback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            // the radio's own sound is music, so anything else belongs to another app
            if (logic.waiting && configs.any { counts(it) && !isMusic(it) }) logic.onForeignVoice(SystemClock.elapsedRealtime())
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

    /** how many recordings go on, the app's own not counted; null: the system does not tell */
    private fun recordings(): Int? =
        try { audio.activeRecordingConfigurations.size - (if (OwnMic.active) 1 else 0) } catch (_: Throwable) { null }

    private fun evaluateMic() {
        val count = recordings() ?: return
        val recording = count > 0
        if (recording != lastRecording) DebugLog.i("Audio", if (recording) "другое приложение записывает с микрофона (записей: $count)" else "чужая запись с микрофона закончилась")
        lastRecording = recording
        when (logic.onRecording(mode(), recording, player.wantsToPlay, SystemClock.elapsedRealtime())) {
            OtherAudio.Action.PAUSE -> { DebugLog.i("Audio", "пауза: идёт запись с микрофона (голосовое сообщение)"); player.pause() }
            OtherAudio.Action.RESUME -> { DebugLog.i("Audio", "запись с микрофона закончилась — радио снова играет"); resume() }
            else -> Unit
        }
        sayRefusal()
    }

    /**
     * The player paused itself because another app took the audio focus for good. [wasPlaying]: the radio was playing
     * right before — a radio the listener had paused stays paused.
     */
    fun focusLost(wasPlaying: Boolean) {
        logic.onFocusLost(mode(), wasPlaying, SystemClock.elapsedRealtime())
        if (wasPlaying) DebugLog.i("Audio", "фокус забрало другое приложение — " +
            when {
                !logic.waiting -> "радио ждёт нажатия"
                afterMusic() -> "после голосового или видео радио продолжит сразу, после музыки и YouTube — через 5 с тишины"
                else -> "после голосового или видео радио продолжит, после музыки — только по нажатию"
            })
        sayRefusal()
    }

    /** The player was told to play: by the listener, unless the watcher did it. Sounds already there are no reason to pause. */
    fun played() {
        if (resuming) return
        if (logic.expecting) DebugLog.i("Audio", "нажато ▶ — радио больше не ждёт конца чужого звука")
        val others = foreign()?.size ?: 0
        val recording = (recordings() ?: 0) > 0
        logic.onUserPlay(others, recording)
        if (recording) DebugLog.i("Audio", "радио включено во время чужой записи с микрофона — эта запись ему не помеха")
        // quieter because of a sound the listener has now agreed to: back to full volume
        player.setVolume(1f)
        if (others > 0) DebugLog.i("Audio", "радио включено при чужом звуке (плееров: $others) — он не помеха, пауза будет только из-за нового")
    }

    /**
     * The radio's own sound has come or gone. A recording or a video may have begun while there was nothing to pause:
     * both are looked at again, the mic at once, the sounds when the list of the system has settled (D-214).
     */
    fun soundChanged() {
        if (player.isPlaying) evaluateMic()
        handler.removeCallbacks(check)
        handler.postDelayed(check, SETTLE_MS)
    }

    /** The app itself starts the player: no press of the listener, a recording that goes on still pauses it. */
    fun byItself(start: () -> Unit) {
        val before = resuming
        resuming = true
        try { start() } finally { resuming = before }
    }

    /** The listener pressed pause. The radio is silent already when it waits, so the player itself reports nothing. */
    fun pausedByListener() {
        if (logic.expecting) DebugLog.i("Audio", "нажата пауза — радио больше не ждёт конца чужого звука")
        logic.onUserPause()
        handler.removeCallbacks(check)
        handler.postDelayed(check, SETTLE_MS)
    }

    private fun sayRefusal() {
        val why = when (logic.takeRefusal() ?: return) {
            OtherAudio.Refusal.TOO_LATE -> "прошло больше 10 минут"
            OtherAudio.Refusal.PRESS_ONLY -> "это музыка, выбрано «ждать нажатия»"
            OtherAudio.Refusal.NOT_HEARD -> "за 15 с после потери фокуса чужого звука не было, этот звук — уже другой"
            OtherAudio.Refusal.LEFT_ALONE -> "выбрано «не трогать»"
            OtherAudio.Refusal.TAKEN_AGAIN -> "перехваты: звук забирали сразу после возврата"
        }
        DebugLog.i("Audio", "радио само не продолжит: $why")
    }

    private fun resume() {
        byItself { player.setVolume(1f); player.play() }
    }

    private fun isMusic(c: AudioPlaybackConfiguration) = c.audioAttributes.contentType == AudioAttributes.CONTENT_TYPE_MUSIC

    /** media, games and unnamed sounds; a voice message at the ear only while the radio waits for its end */
    private fun counts(c: AudioPlaybackConfiguration): Boolean = when (c.audioAttributes.usage) {
        AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_GAME, AudioAttributes.USAGE_UNKNOWN -> true
        AudioAttributes.USAGE_VOICE_COMMUNICATION -> logic.waiting
        else -> false
    }

    /** "is it music" of every sounding player but the radio's own; null: the system does not tell */
    private fun foreign(): List<Boolean>? {
        val all = try { audio.activePlaybackConfigurations.filter(::counts).map(::isMusic) } catch (_: Throwable) { return null }
        val others = if (player.isPlaying) all - true else all
        return if (OwnSound.active) others - true else others
    }

    fun stop() {
        handler.removeCallbacks(check)
        handler.removeCallbacks(checkMic)
        try { audio.unregisterAudioPlaybackCallback(callback) } catch (_: Throwable) {}
        try { audio.unregisterAudioRecordingCallback(micCallback) } catch (_: Throwable) {}
    }

    private fun evaluate() {
        val foreign = foreign() ?: return
        val others = foreign.size
        val music = foreign.any { it }
        if (others != lastOthers) DebugLog.i("Audio", if (others > 0) "другое приложение играет ${if (music) "музыку" else "видео или голос"} (плееров: $others)" else "чужой звук закончился")
        lastOthers = others
        val m = mode()
        val counted = logic.checkAt != null
        val action = logic.onChange(m, others, player.wantsToPlay, SystemClock.elapsedRealtime(), music, afterMusic())
        handler.removeCallbacks(check)
        logic.checkAt?.let {
            if (!counted) DebugLog.i("Audio", "после музыки радио ждёт 5 с тишины")
            handler.postDelayed(check, (it - SystemClock.elapsedRealtime()).coerceAtLeast(1))
        }
        sayRefusal()
        when (action) {
            OtherAudio.Action.DUCK -> { DebugLog.i("Audio", "приглушаю радио до ${(m.volume * 100).toInt()} %"); player.setVolume(m.volume) }
            OtherAudio.Action.RESTORE -> { DebugLog.i("Audio", "громкость радио — обратно"); player.setVolume(1f) }
            OtherAudio.Action.PAUSE -> { DebugLog.i("Audio", "пауза: играет другое приложение"); player.pause() }
            OtherAudio.Action.RESUME -> { DebugLog.i("Audio", if (counted) "тишина 5 с после музыки — радио снова играет" else "чужой звук закончился — радио снова играет"); resume() }
            OtherAudio.Action.NONE -> Unit
        }
    }

    companion object {
        const val SETTLE_MS = 800L
        const val MIC_SETTLE_MS = 200L
    }
}
