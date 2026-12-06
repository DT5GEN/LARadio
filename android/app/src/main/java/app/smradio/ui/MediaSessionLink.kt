package app.smradio.ui

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.smradio.playback.PlaybackService
import com.google.common.util.concurrent.ListenableFuture

/** [PlayerSession] over a Media3 MediaController bound to [PlaybackService]. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class MediaSessionLink(context: Context) : PlayerSession {
    private val context = context.applicationContext
    private var controller: MediaController? = null
    private var future: ListenableFuture<MediaController>? = null
    private var playerListener: Player.Listener? = null

    override fun connect(onChange: () -> Unit, onExtras: (SessionExtras) -> Unit, onReady: (PlaybackActions) -> Unit) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val sessionListener = object : MediaController.Listener {
            override fun onExtrasChanged(controller: MediaController, extras: Bundle) = onExtras(extrasOf(extras))
        }
        val f = MediaController.Builder(context, token).setListener(sessionListener).buildAsync()
        future = f
        f.addListener({
            val c = f.get()
            val listener = object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = onChange()
            }
            c.addListener(listener)
            playerListener = listener
            controller = c
            onReady(PlaybackActions(ControllerPlayer(c)))
        }, ContextCompat.getMainExecutor(context))
    }

    override fun snapshot(): SessionSnapshot? {
        val c = controller ?: return null
        val md = c.mediaMetadata
        return SessionSnapshot(
            mediaId = c.currentMediaItem?.mediaId,
            itemTitle = c.currentMediaItem?.mediaMetadata?.title?.toString(),
            title = md.title?.toString(),
            artist = md.artist?.toString(),
            isPlaying = c.isPlaying,
            playWhenReady = c.playWhenReady,
            buffering = c.playbackState == Player.STATE_BUFFERING,
            positionMs = c.currentPosition,
            durationMs = c.duration.takeIf { it != C.TIME_UNSET },
            error = c.playerError?.errorCodeName,
        )
    }

    override fun release() {
        playerListener?.let { controller?.removeListener(it) }
        future?.let { MediaController.releaseFuture(it) }
        controller = null
    }

    private fun extrasOf(b: Bundle) = SessionExtras(
        errorStationId = b.getString(PlaybackService.EXTRA_ERROR_STATION),
        status = b.getString(PlaybackService.EXTRA_STATUS) ?: PlaybackService.STATUS_OK,
        kbps = b.getInt(PlaybackService.EXTRA_KBPS, 0),
        format = b.getString(PlaybackService.EXTRA_FORMAT) ?: "",
        quality = b.getString(PlaybackService.EXTRA_QUALITY) ?: "",
        track = b.getString(PlaybackService.EXTRA_TRACK),
    )
}
