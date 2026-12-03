package app.smradio.playback.rec

/**
 * Keeping the process alive while a song is finished in the background (D-067): the player may be paused or the app
 * swiped away, and without a foreground service Android may kill the process and the file is lost. The service runs
 * exactly while [RecState.background] is set; [next] says what to do with it.
 */
object RecKeepAlive {
    enum class Action { START, UPDATE, STOP, NONE }

    /** [background]: the song being finished; [running]: the service is up; [shown]: the title in its notification */
    fun next(background: String?, running: Boolean, shown: String?): Action = when {
        background != null && !running -> Action.START
        background != null && background != shown -> Action.UPDATE
        background == null && running -> Action.STOP
        else -> Action.NONE
    }
}
