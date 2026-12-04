package app.smradio.playback

/**
 * The app's own microphone use ("breathe on the glass", a few seconds): the watcher of other apps' recordings
 * must not take it for a voice message and pause the radio (D-128).
 */
object OwnMic {
    @Volatile var active: Boolean = false
}
