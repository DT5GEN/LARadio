package app.smradio.playback

/**
 * The few things the screens need from the media session ([app.smradio.ui.ControllerPlayer] over Media3's
 * MediaController in the app, a fake in tests). Items are media ids: a station id or "rec:<recording id>".
 */
interface RadioPlayer {
    enum class State { IDLE, BUFFERING, READY, ENDED }

    val currentId: String?
    val itemCount: Int
    val playWhenReady: Boolean
    /** play is asked for, but Android has silenced it for a while: another app has the sound */
    val silenced: Boolean get() = false
    val state: State
    /** null while unknown (live streams, not yet loaded) */
    val durationMs: Long?
    /** where the current item is now (0 for a live stream that has not started) */
    val positionMs: Long

    /** [startMs] null = the default position (the live edge of a station). */
    fun setItems(ids: List<String>, index: Int, startMs: Long? = null)
    fun prepare()
    fun play()
    fun pause()
    fun seekTo(ms: Long)
    fun seekToStart()
    fun next()
    fun previous()
    fun clear()
    /** Stop loading and drop the buffer; the item stays, a later prepare() loads it again. */
    fun stop()
    /** Drop the buffer and continue from the live broadcast (session command of PlaybackService). */
    fun goLive()
    /** Saved songs in a random order (the radio never shuffles) — D-126. */
    fun setShuffle(on: Boolean)
    /** 0..1, of the player itself, not of the phone */
    fun setVolume(v: Float)
}
