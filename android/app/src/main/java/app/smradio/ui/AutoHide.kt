package app.smradio.ui

/**
 * When the controls of the landscape lyrics page hide: [AFTER_MS] after the last touch, never while a finger is on
 * the screen or while [tick] is told to hold them (the translation, a note, listening). A touch on hidden controls
 * only brings them back: [down] says so, and the page keeps that tap from the text. Times are milliseconds of one
 * clock.
 */
class AutoHide(private val afterMs: Long = AFTER_MS) {
    var shown = true
        private set
    private var lastMs: Long? = null
    private var pressed = false

    /** a finger came down; true: the controls were hidden and this touch only brings them back */
    fun down(nowMs: Long): Boolean {
        val revealOnly = !shown
        shown = true
        pressed = true
        lastMs = nowMs
        return revealOnly
    }

    /** the finger moves: scrolling counts as touching */
    fun moved(nowMs: Long) {
        lastMs = nowMs
    }

    fun up(nowMs: Long) {
        pressed = false
        lastMs = nowMs
    }

    /** the page asks often; returns whether the controls show */
    fun tick(nowMs: Long, hold: Boolean): Boolean {
        val last = lastMs ?: nowMs.also { lastMs = it }
        if (hold || pressed) {
            shown = true
            lastMs = nowMs
        } else if (nowMs - last >= afterMs) {
            shown = false
        }
        return shown
    }

    companion object {
        const val AFTER_MS = 4_000L
    }
}
