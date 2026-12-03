package app.smradio.playback

/**
 * A buffer profile is part of the ExoPlayer instance, so a new profile means a new player. Rebuilding it while sound
 * plays restarts a saved recording from 0 and reconnects a station (a gap of the start buffer), so it waits for a pause
 * or the next station.
 */
object ProfileChange {
    fun applyNow(playing: Boolean): Boolean = !playing

    /** Where the rebuilt player starts: the same second for a saved recording, the live edge (null) for a station. */
    fun startPositionMs(mediaId: String?, positionMs: Long): Long? =
        if (MediaIds.isRecording(mediaId)) positionMs.coerceAtLeast(0) else null
}
