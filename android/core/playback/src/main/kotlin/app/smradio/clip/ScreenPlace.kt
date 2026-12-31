package app.smradio.clip

/**
 * What is drawn on, [S], and the place [P] the phone gives for it. The phone turned over while another app is in front
 * makes one picture fail though the place stays: then it is made anew, and the picture does not stand still for good (D-261).
 */
class ScreenPlace<P : Any, S : Any>(private val make: (P) -> S, private val drop: (S) -> Unit) {
    private var place: P? = null
    private var made: S? = null
    private var triedMs = 0L

    /** A new place; null: it is gone. False: nothing can be drawn on it yet, it is tried again later. */
    fun put(place: P?, nowMs: Long): Boolean {
        forget()
        this.place = place
        if (place != null) attempt(place, nowMs)
        return place == null || made != null
    }

    /** What to draw on now; null: nothing yet. */
    fun at(nowMs: Long): S? {
        val p = place
        if (made == null && p != null && nowMs - triedMs >= AGAIN_MS) attempt(p, nowMs)
        return made
    }

    /** The picture could not be shown. */
    fun lost(nowMs: Long) { forget(); triedMs = nowMs }

    private fun attempt(place: P, nowMs: Long) {
        triedMs = nowMs
        made = try { make(place) } catch (_: Exception) { null }
    }

    private fun forget() { made?.let { made = null; drop(it) } }

    companion object { const val AGAIN_MS = 250L }
}
