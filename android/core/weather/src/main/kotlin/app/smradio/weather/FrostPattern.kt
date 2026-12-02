package app.smradio.weather

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min

/**
 * The picture of the weather glass, worked out on the processor once per change (not every frame: the equalizer
 * redraws the screen all the time, a shader running under it would cost battery on every frame). Coordinates are
 * in dp, so the pattern looks the same on every phone.
 *
 * Frost grows from the edges inward: with a light frost (0 °C) only a margin, at −10 °C the whole glass. Inside
 * the covered part: feathery crystal lines (ridged noise) over a fine haze. Fog is an even haze with soft blotches.
 * Never fully opaque ([MAX_ALPHA]): the interface must stay readable.
 */
object FrostPattern {
    const val MAX_ALPHA = 0.85f
    /** the glass colour: white with a touch of blue */
    const val RGB = 0xE6F2FF

    private fun hash(x: Int, y: Int, seed: Int): Float {
        var h = x * 374761393 + y * 668265263 + seed * 144269504
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFFFF) / 16777215f
    }

    private fun noise(x: Float, y: Float, seed: Int): Float {
        val ix = floor(x).toInt()
        val iy = floor(y).toInt()
        val fx = x - ix
        val fy = y - iy
        val ux = fx * fx * (3 - 2 * fx)
        val uy = fy * fy * (3 - 2 * fy)
        val a = hash(ix, iy, seed)
        val b = hash(ix + 1, iy, seed)
        val c = hash(ix, iy + 1, seed)
        val d = hash(ix + 1, iy + 1, seed)
        return (a + (b - a) * ux) + ((c + (d - c) * ux) - (a + (b - a) * ux)) * uy
    }

    private fun fbm(x: Float, y: Float, seed: Int, octaves: Int = 5): Float {
        var v = 0f
        var amp = 0.5f
        var px = x
        var py = y
        repeat(octaves) {
            v += amp * noise(px, py, seed)
            px = px * 2.03f + 1.7f
            py = py * 2.03f + 9.2f
            amp *= 0.5f
        }
        return v
    }

    /** How opaque the glass is at ([x], [y]) dp of a [w]×[h] dp screen, 0..[MAX_ALPHA]. */
    fun alpha(x: Float, y: Float, w: Float, h: Float, frost: Float, fog: Float, seed: Int = 7): Float {
        var frostA = 0f
        if (frost > 0.001f) {
            // 0 at the edge, 0.5 in the middle (of the shorter side)
            val e = min(min(x, w - x), min(y, h - y)) / min(w, h)
            val reach = frost * 0.6f
            val n = fbm(x / 60f, y / 60f, seed)
            val cover = (((reach - e - (n - 0.5f) * 0.2f * frost) / 0.08f) + 0.5f).coerceIn(0f, 1f)
            if (cover > 0f) {
                val r = 1f - abs(2f * fbm(x / 35f + 3.1f, y / 35f + 7.7f, seed + 1) - 1f)
                val ridge = r * r * r * r * r * r
                val haze = fbm(x / 12f, y / 12f, seed + 2, octaves = 3)
                frostA = cover * (0.12f + 0.6f * ridge + 0.18f * haze) * (0.55f + 0.45f * frost)
            }
        }
        val fogA = if (fog > 0.001f) fog * (0.22f + 0.12f * fbm(x / 40f, y / 40f, seed + 3, octaves = 3)) else 0f
        return (frostA + fogA * (1f - frostA)).coerceIn(0f, MAX_ALPHA)
    }

    /**
     * The picture as ARGB pixels of a [cols]×[rows] grid, each cell [cellDp] dp (a coarse grid, scaled up smoothly
     * when drawn: frost is soft anyway).
     */
    fun render(cols: Int, rows: Int, cellDp: Float, frost: Float, fog: Float): IntArray {
        val out = IntArray(cols * rows)
        val w = cols * cellDp
        val h = rows * cellDp
        for (j in 0 until rows) for (i in 0 until cols) {
            val a = alpha((i + 0.5f) * cellDp, (j + 0.5f) * cellDp, w, h, frost, fog)
            out[j * cols + i] = ((a * 255).toInt() shl 24) or RGB
        }
        return out
    }
}
