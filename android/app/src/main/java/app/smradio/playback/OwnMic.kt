package app.smradio.playback

/**
 * The app's own microphone use ("breathe on the glass", a few seconds): the watcher of other apps' recordings
 * must not take it for a voice message and pause the radio (D-128).
 */
object OwnMic {
    @Volatile var active: Boolean = false
}

/** The app's own second sound (a piece of a song before it is sent, D-242): not another app that plays. */
object OwnSound {
    @Volatile var active: Boolean = false
}
