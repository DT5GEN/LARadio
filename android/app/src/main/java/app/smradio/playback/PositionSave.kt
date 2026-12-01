package app.smradio.playback

/**
 * When to remember the position of a playing saved recording. The pause saves it too; this covers a process killed
 * while playing (the headset Play button then resumes at most [INTERVAL_MS] earlier than where it stopped).
 */
object PositionSave {
    const val INTERVAL_MS = 5_000L

    fun due(now: Long, lastSaved: Long, playing: Boolean, mediaId: String?): Boolean =
        playing && MediaIds.isRecording(mediaId) && now - lastSaved >= INTERVAL_MS
}
