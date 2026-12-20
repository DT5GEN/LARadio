package app.smradio.ui

/** What shows over the text of the landscape lyrics page. */
enum class LyricsControls {
    NONE,

    /** only the timing row: −5, −0.5, +0.5, +5 */
    SHIFT,

    /** the title, the notes, the timing row, the buttons under it */
    ALL,
}

/**
 * The controls of the landscape lyrics page: everything when the page opens and while the text is scrolled, only the
 * timing row after a tap on a line; gone [AFTER_MS] after the last touch, never while a finger is on the screen or
 * while [tick] is told to hold them (the translation, a note, listening). Times are milliseconds of one clock.
 */
class AutoHide(private val afterMs: Long = AFTER_MS) {
    var level = LyricsControls.ALL
        private set
    private var lastMs: Long? = null
    private var pressed = false

    /** a finger came down: it keeps what shows, and brings nothing by itself */
    fun down(nowMs: Long) {
        pressed = true
        lastMs = nowMs
    }

    fun up(nowMs: Long) {
        pressed = false
        lastMs = nowMs
    }

    /** a line of the text was tapped */
    fun tapped(nowMs: Long) {
        if (level == LyricsControls.NONE) level = LyricsControls.SHIFT
        lastMs = nowMs
    }

    /** the text moves under the finger, or still runs after it */
    fun scrolled(nowMs: Long) {
        level = LyricsControls.ALL
        lastMs = nowMs
    }

    /** the page asks often; returns what shows */
    fun tick(nowMs: Long, hold: Boolean): LyricsControls {
        val last = lastMs ?: nowMs.also { lastMs = it }
        if (hold) {
            level = LyricsControls.ALL
            lastMs = nowMs
        } else if (pressed) {
            lastMs = nowMs
        } else if (nowMs - last >= afterMs) {
            level = LyricsControls.NONE
        }
        return level
    }

    companion object {
        const val AFTER_MS = 4_000L
    }
}
