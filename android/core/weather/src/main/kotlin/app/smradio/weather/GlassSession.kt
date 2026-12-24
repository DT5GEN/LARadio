package app.smradio.weather

import java.util.Random
import kotlin.math.hypot

/**
 * The "glass" mode (a tap on the weather corner) as plain logic, so the screen only draws it and passes touches:
 * a swipe scrapes the ice off ([GlassWipe]) and, in a frost, bits of it fall; a finger held still thaws its spot; a
 * heard breath fogs the bottom of the glass ([BreathFog]); the mode goes idle [IDLE_MS] after the last touch.
 * Units are dp and milliseconds; [random] only scatters the crumbs.
 */
class GlassSession(val w: Float, val h: Float, val wipe: GlassWipe = GlassWipe(w, h), private val random: Random = Random()) {
    /** a bit of scraped-off ice: position in dp, speed in dp per second, [life] 1 → 0 */
    class Crumb(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float, val size: Float)

    /** what changed in one frame: the wiped places, the falling crumbs, the breath fog */
    class Step(val wipe: Boolean, val crumbs: Boolean, val breath: Boolean)

    val breath = BreathFog()
    private val _crumbs = ArrayList<Crumb>()
    val crumbs: List<Crumb> get() = _crumbs

    private var holding = false
    private var anchorX = 0f
    private var anchorY = 0f
    private var movedAt = 0L
    private var touchedAt = 0L
    private var breathUntil = 0L

    fun down(x: Float, y: Float, now: Long) {
        holding = true
        anchorX = x; anchorY = y
        movedAt = now; touchedAt = now
    }

    /** The finger moved to ([x], [y]): past a small tremble it scrapes. Returns whether the wiped places changed. */
    fun move(x: Float, y: Float, now: Long, frost: Float): Boolean {
        touchedAt = now
        if (hypot(x - anchorX, y - anchorY) <= SLOP) return false
        val changed = wipe.scrape(anchorX, anchorY, x, y)
        if (changed && frost > CRUMB_FROST && _crumbs.size < MAX_CRUMBS) {
            repeat(if (frost > 0.75f) 7 else 5) {
                _crumbs += Crumb(
                    x + (random.nextFloat() - 0.5f) * 12f, y + (random.nextFloat() - 0.5f) * 6f,
                    (random.nextFloat() - 0.5f) * 160f, random.nextFloat() * 80f - 60f,
                    0.7f + random.nextFloat() * 0.5f, 0.8f + random.nextFloat() * 2.4f,
                )
            }
        }
        anchorX = x; anchorY = y
        movedAt = now
        return changed
    }

    fun up(now: Long) {
        holding = false
        touchedAt = now
    }

    /** anything that counts as using the mode (opening it, listening for a breath) */
    fun touched(now: Long) { touchedAt = now }

    /** a frame from the microphone: a breath keeps the fog growing a moment longer */
    fun heard(now: Long, breathing: Boolean) {
        if (breathing) breathUntil = now + BREATH_HOLD_MS
    }

    fun frame(dtMs: Long, now: Long, frost: Float, wiping: Boolean): Step {
        val dt = dtMs.coerceIn(0, 100)
        val thawed = wiping && holding && now - movedAt > STILL_MS && wipe.thaw(anchorX, anchorY, dt, frost)
        val fell = _crumbs.isNotEmpty()
        if (fell) {
            val s = dt / 1000f
            for (c in _crumbs) { c.vy += GRAVITY * s; c.x += c.vx * s; c.y += c.vy * s; c.life -= s * 1.3f }
            _crumbs.removeAll { it.life <= 0f || it.y > h }
        }
        val breathing = now < breathUntil
        val fogged = breath.visible || breathing
        if (fogged) breath.step(dt, breathing)
        return Step(thawed, fell, fogged)
    }

    /** Time passes: the ice grows back, except under a finger. Returns whether anything changed. */
    fun regrow(dtMs: Long): Boolean = !holding && wipe.regrow(dtMs)

    fun idle(now: Long) = now - touchedAt >= IDLE_MS

    fun clearCrumbs() = _crumbs.clear()

    companion object {
        /** a tremble smaller than this (dp) is not a swipe */
        const val SLOP = 6f
        const val STILL_MS = 150L
        const val IDLE_MS = 20_000L
        const val BREATH_HOLD_MS = 150L
        const val MAX_CRUMBS = 200
        /** below this frost (about −4 °C) the ice is too thin to crumble */
        const val CRUMB_FROST = 0.4f
        const val GRAVITY = 900f
    }
}
