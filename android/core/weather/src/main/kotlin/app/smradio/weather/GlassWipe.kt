package app.smradio.weather

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * What has been wiped off the weather glass: a coarse grid over the screen in dp (each cell 0 = iced over, 1 = wiped
 * clean), drawn as a soft mask over the frost and fog. A swipe scrapes a path at once; a finger held still thaws a
 * round spot that shows at once and grows from the middle (the whole spot: ≈5 s at −5 °C, ≈10 s in a hard frost);
 * everything grows back over a few
 * minutes. Plain Kotlin: the screen feeds it touches and time.
 */
class GlassWipe(val w: Float, val h: Float, val cell: Float = CELL) {
    val cols = (w / cell).toInt() + 1
    val rows = (h / cell).toInt() + 1
    /** row by row, 0..1 */
    val clear = FloatArray(cols * rows)

    fun isUntouched() = clear.all { it == 0f }

    fun clearAt(x: Float, y: Float): Float {
        val i = (x / cell).toInt().coerceIn(0, cols - 1)
        val j = (y / cell).toInt().coerceIn(0, rows - 1)
        return clear[j * cols + i]
    }

    /** The same places of the glass on a screen turned [from] one way [to] another. */
    fun turned(from: GlassTurn, to: GlassTurn): GlassWipe {
        val out = GlassWipe(to.screenW, to.screenH, cell)
        for (j in 0 until out.rows) for (i in 0 until out.cols) {
            val sx = (i + 0.5f) * cell
            val sy = (j + 0.5f) * cell
            val x = to.glassX(sx, sy)
            val y = to.glassY(sx, sy)
            out.clear[j * out.cols + i] = clearAt(from.screenX(x, y), from.screenY(x, y))
        }
        return out
    }

    /** cells around ([x], [y]) within [r] (and a soft rim out to 1.4 r) */
    private fun around(x: Float, y: Float, r: Float, apply: (index: Int, d: Float) -> Unit) {
        val rim = r * 1.4f
        val i0 = ((x - rim) / cell).toInt().coerceAtLeast(0); val i1 = ((x + rim) / cell).toInt().coerceAtMost(cols - 1)
        val j0 = ((y - rim) / cell).toInt().coerceAtLeast(0); val j1 = ((y + rim) / cell).toInt().coerceAtMost(rows - 1)
        for (j in j0..j1) for (i in i0..i1) {
            val d = hypot((i + 0.5f) * cell - x, (j + 0.5f) * cell - y) / r
            if (d <= 1.4f) apply(j * cols + i, d)
        }
    }

    /** A swipe from (x0, y0) to (x1, y1): scrapes a path [radius] dp wide each side. Returns whether anything changed. */
    fun scrape(x0: Float, y0: Float, x1: Float, y1: Float, radius: Float = SCRAPE_R): Boolean {
        var changed = false
        val len = hypot(x1 - x0, y1 - y0)
        val steps = max(1, (len / (cell * 0.5f)).toInt())
        for (s in 0..steps) {
            val t = s / steps.toFloat()
            around(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, radius) { k, d ->
                val v = if (d <= 1f) 1f else (1.4f - d) / 0.4f
                if (v > clear[k]) { clear[k] = v; changed = true }
            }
        }
        return changed
    }

    /** A finger held still at ([x], [y]) for [dtMs] more: the warmth thaws a round spot, the middle first. */
    fun thaw(x: Float, y: Float, dtMs: Long, frost: Float): Boolean {
        var changed = false
        val step = dtMs / thawMs(frost)
        around(x, y, THAW_R) { k, d ->
            // the middle melts through in a quarter of the time, the edge of the spot at [thawMs]: a spot that
            // shows at once and grows outward
            val speed = if (d > 1.2f) 0f else 1f / (0.25f + 0.75f * d)
            val v = min(1f, clear[k] + step * speed)
            if (v > clear[k]) { clear[k] = v; changed = true }
        }
        return changed
    }

    /** Time passes: the ice grows back (all of it over [fullMs]). Returns whether anything changed. */
    fun regrow(dtMs: Long, fullMs: Long = REGROW_MS): Boolean {
        val step = dtMs / fullMs.toFloat()
        var changed = false
        for (k in clear.indices) if (clear[k] > 0f) { clear[k] = max(0f, clear[k] - step); changed = true }
        return changed
    }

    companion object {
        const val CELL = 6f
        const val SCRAPE_R = 16f
        const val THAW_R = 26f
        const val REGROW_MS = 6 * 60_000L

        /** How long a still finger takes to thaw through: ≈5 s at −5 °C, 10 s at −10 °C and colder; fog — a moment. */
        fun thawMs(frost: Float): Float = (10_000f * frost.coerceIn(0f, 1f).pow(1.3f)).coerceIn(1200f, 10_000f)
    }
}
