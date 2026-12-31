package app.smradio.clip

/**
 * When the filming screen is drawn: at the beat of the screen, thirty times a second. Turned over behind another app,
 * the phone (Samsung, Android 14) stops the beat for good though the screen is seen again: then a timer goes on (D-261).
 */
class FrameBeat {
    /** false: another app is in front */
    @Volatile var seen = true
    private var beatMs = 0L
    private var drawnMs = 0L

    /** The screen beats; true: draw now. */
    fun vsync(ms: Long): Boolean { beatMs = ms; return due(ms) }

    /** The timer has come; true: draw now. */
    fun timer(ms: Long): Boolean = silent(ms) && due(ms)

    /** in how long the timer comes again */
    fun nextMs(ms: Long): Long = if (silent(ms)) FRAME_MS else SILENT_MS

    private fun silent(ms: Long) = seen && ms - beatMs >= SILENT_MS
    private fun due(ms: Long): Boolean = (ms - drawnMs >= LEAST_MS).also { if (it) drawnMs = ms }

    companion object {
        const val SILENT_MS = 250L
        private const val FRAME_MS = 33L
        private const val LEAST_MS = 30L
    }
}
