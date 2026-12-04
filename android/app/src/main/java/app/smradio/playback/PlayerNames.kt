package app.smradio.playback

import androidx.media3.common.Player

/** Readable names of Media3 player codes for the log (D-130, moved out of PlaybackService). */
object PlayerNames {
    fun state(s: Int) = when (s) {
        Player.STATE_IDLE -> "IDLE"
        Player.STATE_BUFFERING -> "BUFFERING"
        Player.STATE_READY -> "READY"
        Player.STATE_ENDED -> "ENDED"
        else -> "?$s"
    }

    fun transition(r: Int) = when (r) {
        Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> "AUTO"
        Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> "PLAYLIST_CHANGED"
        Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> "REPEAT"
        Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> "SEEK"
        else -> "?$r"
    }

    fun playWhenReadyReason(r: Int) = when (r) {
        Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> "команда пользователя"
        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> "потерян аудиофокус"
        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> "отключены наушники"
        Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE -> "внешнее управление"
        Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM -> "конец элемента"
        else -> "?$r"
    }
}
