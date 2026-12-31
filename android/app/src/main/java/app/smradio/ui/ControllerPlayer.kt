package app.smradio.ui

import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import app.smradio.playback.PlaybackService
import app.smradio.playback.RadioPlayer

/** [RadioPlayer] over the app's MediaController (the session lives in [PlaybackService]). */
class ControllerPlayer(private val c: MediaController) : RadioPlayer {
    override val currentId: String? get() = c.currentMediaItem?.mediaId
    override val itemCount: Int get() = c.mediaItemCount
    override val playWhenReady: Boolean get() = c.playWhenReady
    override val silenced: Boolean get() = c.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE
    override val state: RadioPlayer.State
        get() = when (c.playbackState) {
            Player.STATE_BUFFERING -> RadioPlayer.State.BUFFERING
            Player.STATE_READY -> RadioPlayer.State.READY
            Player.STATE_ENDED -> RadioPlayer.State.ENDED
            else -> RadioPlayer.State.IDLE
        }
    override val durationMs: Long? get() = c.duration.takeIf { it != C.TIME_UNSET && it >= 0 }
    override val positionMs: Long get() = c.currentPosition.coerceAtLeast(0)

    override fun setItems(ids: List<String>, index: Int, startMs: Long?) =
        c.setMediaItems(ids.map { MediaItem.Builder().setMediaId(it).build() }, index, startMs ?: C.TIME_UNSET)

    override fun prepare() = c.prepare()
    override fun play() = c.play()
    override fun pause() = c.pause()
    override fun seekTo(ms: Long) = c.seekTo(ms)
    override fun seekToStart() = c.seekToDefaultPosition()
    override fun next() = c.seekToNextMediaItem()
    override fun previous() = c.seekToPreviousMediaItem()
    override fun clear() = c.clearMediaItems()
    override fun setShuffle(on: Boolean) { c.shuffleModeEnabled = on }

    override fun setVolume(v: Float) { c.volume = v }

    override fun stop() = c.stop()

    override fun goLive() {
        c.sendCustomCommand(SessionCommand(PlaybackService.CMD_GO_LIVE, Bundle.EMPTY), Bundle.EMPTY)
    }
}
