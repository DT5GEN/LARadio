package app.smradio.ui

import app.smradio.playback.PlaybackService

/**
 * The connection to the playback service as the player screen sees it ([MediaSessionLink] over a Media3
 * MediaController); a fake in the ViewModel tests.
 */
interface PlayerSession {
    /**
     * Connects once. [onChange]: something in the player changed; [onExtras]: the service sent its status;
     * [onReady]: connected, the play commands go to [PlaybackActions] from now on.
     */
    fun connect(onChange: () -> Unit, onExtras: (SessionExtras) -> Unit, onReady: (PlaybackActions) -> Unit)
    /** the player now; null until connected */
    fun snapshot(): SessionSnapshot?
    fun release()
}

/** The player read in one go. */
data class SessionSnapshot(
    val mediaId: String? = null,
    /** the current item's own title: the station name */
    val itemTitle: String? = null,
    /** the session's metadata: the song (for the notification) or a recording's title and artist */
    val title: String? = null,
    val artist: String? = null,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0,
    /** null: unknown (the radio) */
    val durationMs: Long? = null,
    /** the player's error code name, null without an error */
    val error: String? = null,
)

/** What the service publishes beside the player ([PlaybackService] extras). */
data class SessionExtras(
    val errorStationId: String? = null,
    val status: String = PlaybackService.STATUS_OK,
    val kbps: Int = 0,
    val format: String = "",
    /** "high" / "medium" / "low" */
    val quality: String = "",
    /** the song from the stream metadata */
    val track: String? = null,
)
