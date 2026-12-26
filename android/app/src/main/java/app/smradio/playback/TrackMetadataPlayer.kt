package app.smradio.playback

import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import java.util.concurrent.CopyOnWriteArraySet

/**
 * The player as the media session sees it (D-144): the same player, but its metadata carries the song heard now
 * ("Artist — Title") and the station, so the notification, the lock screen, the car and Bluetooth show who sings.
 * The station item itself keeps its name: the stream's raw titles are cleaned first ([NowPlayingText], IcyMetadata).
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class TrackMetadataPlayer(
    player: Player,
    /** a pause pressed anywhere: the app, the notification, a headset; also when the radio is silent already */
    private val onPause: () -> Unit = {},
    /** a play pressed there, before the player acts on it; also when play is asked for already and Android has silenced it */
    private val onPlay: () -> Unit = {},
) : ForwardingPlayer(player) {
    private val listeners = CopyOnWriteArraySet<Player.Listener>()
    private var lines: NowPlayingText? = null

    override fun addListener(listener: Player.Listener) {
        super.addListener(listener)
        listeners += listener
    }

    override fun removeListener(listener: Player.Listener) {
        super.removeListener(listener)
        listeners -= listener
    }

    override fun pause() {
        onPause()
        super.pause()
    }

    override fun play() {
        onPlay()
        super.play()
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (playWhenReady) onPlay() else onPause()
        super.setPlayWhenReady(playWhenReady)
    }

    override fun getMediaMetadata(): MediaMetadata {
        val base = super.getMediaMetadata()
        val l = lines ?: return base
        return base.buildUpon().setTitle(l.title).setDisplayTitle(l.title).setArtist(l.subtitle).setSubtitle(l.subtitle).build()
    }

    /** New lines for the session; null: the item's own metadata (a saved recording). */
    fun show(text: NowPlayingText?) {
        if (text == lines) return
        lines = text
        val meta = mediaMetadata
        val events = Player.Events(FlagSet.Builder().add(Player.EVENT_MEDIA_METADATA_CHANGED).build())
        for (l in listeners) {
            l.onMediaMetadataChanged(meta)
            l.onEvents(this, events)
        }
    }
}
