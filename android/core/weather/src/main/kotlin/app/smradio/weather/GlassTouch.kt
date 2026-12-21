package app.smradio.weather

import kotlin.math.hypot

/**
 * What a finger leaves on the glass while the app is used as usual (the touches themselves go to the app). On a
 * misted glass a touch wipes a wet clear spot and a drag a track; they mist over again in [REMIST_MS]. Ice yields
 * only to a finger held still for [HOLD_MS]: a tap or a scroll must not tear it. Units are dp and milliseconds.
 */
class GlassTouch(w: Float, h: Float) {
    // finer than the scraped ice: a fingertip on a coarse grid comes out square
    val marks = GlassWipe(w, h, cell = 3.5f)
    var touches = 0
        private set

    private var held = false
    private var x = 0f
    private var y = 0f
    private var heldMs = 0L
    private var strayed = false
    private var marked = false

    /** something changes with time: a finger is on the glass or a mark is misting over */
    val busy: Boolean get() = held || marked

    /** Returns whether the marks changed (so do the others). */
    fun down(x: Float, y: Float, fog: Float): Boolean {
        held = true
        strayed = false
        heldMs = 0L
        this.x = x; this.y = y
        touches++
        return fog > MIN && wipe(x, y)
    }

    fun move(x: Float, y: Float, fog: Float): Boolean {
        if (!held) return false
        val d = hypot(x - this.x, y - this.y)
        if (fog > MIN) return d >= STEP && wipe(x, y)
        if (d > GlassSession.SLOP) strayed = true
        return false
    }

    private fun wipe(toX: Float, toY: Float): Boolean {
        val changed = marks.scrape(x, y, toX, toY, SPOT_R)
        x = toX; y = toY
        if (changed) marked = true
        return changed
    }

    fun up() { held = false }

    fun frame(dtMs: Long, frost: Float, fog: Float): Boolean {
        if (held) {
            // the frame before a touch may be a long one: it must not count as holding
            heldMs += dtMs.coerceAtMost(50)
            if (fog > MIN || frost <= MIN || strayed || heldMs < HOLD_MS) return false
            // it has waited long enough: from here the spot opens fast
            val changed = marks.thaw(x, y, dtMs.coerceAtMost(100) * THAW_SPEED, frost)
            if (changed) marked = true
            return changed
        }
        if (!marked) return false
        marks.regrow(dtMs, REMIST_MS)
        marked = !marks.isUntouched()
        return true
    }

    companion object {
        /** less than this on the glass is nothing to wipe */
        const val MIN = 0.02f
        const val SPOT_R = 13f
        /** a drag is wiped in steps of this many dp */
        const val STEP = 3f
        const val HOLD_MS = 800L
        const val REMIST_MS = 30_000L
        private const val THAW_SPEED = 4L
    }
}
