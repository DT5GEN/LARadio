package app.smradio.weather

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** The look of the frost (chosen in the hidden weather test; [AUTO] by default). */
enum class FrostStyle { AUTO, FERN, STARS, MATTE }

/**
 * Frost crystals the way ice grows on a window: "feathers" start at the edges and grow inward — a stem, twigs off it
 * at about 60°, smaller twigs off those; star crystals (six arms) frozen in near the edges; fine needles over a
 * fully frozen glass. Plain Kotlin, deterministic for a seed: the picture is drawn once per change (see the
 * overlay), not every frame. Units are the pixels of the picture ([w]×[h]).
 *
 * [FrostStyle.AUTO] (the user's choice from the sketches): feathers at a light frost; as the glass closes up
 * (frost > 0.6) star crystals join, and over a nearly frozen glass (> 0.8) fine needles fill the gaps.
 */
object FrostCrystals {
    const val FEATHER = 0
    const val TWIG = 1
    const val STAR = 2
    const val NEEDLE = 3

    /** A line of the picture: from (x0, y0) to (x1, y1), how opaque, which kind (the drawing picks the width). */
    fun interface Emit {
        fun line(x0: Float, y0: Float, x1: Float, y1: Float, alpha: Float, kind: Int)
    }

    private fun smooth(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    private fun edge(x: Float, y: Float, w: Int, h: Int) = min(min(x, w - x), min(y, h - y))

    private class Grow(val w: Int, val h: Int, val reach: Float, val rnd: Random, val out: Emit)

    private fun Random.uni(a: Double, b: Double) = (a + nextDouble() * (b - a)).toFloat()

    private fun feather(g: Grow, sx: Float, sy: Float, startAng: Float, length: Float, depth: Int, a0: Float, spacing: Int, kind: Int, both: Boolean) {
        val step = 2f
        val n = (length / step).toInt()
        var x = sx
        var y = sy
        var ang = startAng
        var side = 1
        for (i in 0 until n) {
            val t = i / n.toFloat()
            ang += (g.rnd.nextGaussian() * if (depth == 0) 0.06 else 0.03).toFloat()
            val nx = x + cos(ang) * step
            val ny = y + sin(ang) * step
            if (nx < 0 || ny < 0 || nx >= g.w || ny >= g.h) return
            // the frost thins out towards the middle of the glass and towards the tip of each crystal
            val fade = (1 - smooth(g.reach * 0.55f, g.reach * 1.05f, edge(nx, ny, g.w, g.h))) * (1 - 0.75f * t)
            val a = a0 * fade
            if (a > 0.012f) g.out.line(x, y, nx, ny, a, if (depth < 2 && kind == FEATHER) FEATHER else if (kind == FEATHER) TWIG else kind)
            if (depth < 3 && i % spacing == 0 && i > 2) {
                val bl = length * (1 - t) * g.rnd.uni(0.25, 0.5) * (if (depth > 0) 0.6f else 1f)
                if (bl > 3) {
                    val da = Math.toRadians(60.0 + g.rnd.uni(-8.0, 8.0)).toFloat() * side
                    feather(g, x, y, ang + da, bl, depth + 1, a0 * 0.85f, spacing, kind, false)
                    if (both && depth == 0 && g.rnd.nextDouble() < 0.5) feather(g, x, y, ang - da, bl * 0.8f, depth + 1, a0 * 0.8f, spacing, kind, false)
                }
                side = -side
            }
            x = nx
            y = ny
        }
    }

    /** a point near an edge: [band] how far in; returns x, y */
    private fun nearEdge(g: Grow, band: Float): Pair<Float, Float> {
        val e = abs(g.rnd.nextGaussian().toFloat() * band)
        return when (g.rnd.nextInt(4)) {
            0 -> g.rnd.uni(0.0, g.w.toDouble()) to e
            1 -> g.rnd.uni(0.0, g.w.toDouble()) to g.h - e
            2 -> e to g.rnd.uni(0.0, g.h.toDouble())
            else -> g.w - e to g.rnd.uni(0.0, g.h.toDouble())
        }
    }

    /** away from the nearest edge */
    private fun inward(x: Float, y: Float, w: Int, h: Int): Float {
        val options = listOf(y to (PI / 2).toFloat(), (h - y) to (-PI / 2).toFloat(), x to 0f, (w - x) to PI.toFloat())
        return options.minBy { it.first }.second
    }

    fun generate(w: Int, h: Int, frost: Float, style: FrostStyle, seed: Int, out: Emit) {
        if (frost <= 0.01f || w <= 0 || h <= 0) return
        val g = Grow(w, h, frost * min(w, h) * 0.62f, Random(seed.toLong()), out)
        val per = 2f * (w + h)
        if (style == FrostStyle.MATTE) {
            repeat((per / 70f * (0.4f + frost)).toInt()) {
                val (x, y) = nearEdge(g, 2f)
                feather(g, x, y, inward(x, y, w, h) + g.rnd.uni(-0.5, 0.5), g.reach * g.rnd.uni(0.4, 0.9), 0, 0.7f, 3, FEATHER, false)
            }
        } else {
            val spacing = if (style == FrostStyle.STARS) 4 else 5
            repeat((per / (if (style == FrostStyle.STARS) 60f else 38f) * (0.4f + frost)).toInt()) {
                val (x, y) = nearEdge(g, 3f)
                feather(g, x, y, inward(x, y, w, h) + g.rnd.uni(-0.7, 0.7), g.reach * g.rnd.uni(0.5, 1.15), 0, 0.9f, spacing, FEATHER, style != FrostStyle.STARS)
            }
        }
        val stars = when (style) {
            FrostStyle.STARS -> per / 45f * frost
            FrostStyle.AUTO -> per / 45f * frost * smooth(0.6f, 1f, frost)
            else -> 0f
        }
        repeat(stars.toInt()) {
            val (x, y) = nearEdge(g, g.reach * 0.5f)
            val r = g.rnd.uni(8.0, 26.0) * (0.6f + frost)
            val base = g.rnd.uni(0.0, PI / 3)
            for (k in 0 until 6) feather(g, x, y, base + k * (PI / 3).toFloat(), r, 1, 0.9f, 4, STAR, false)
        }
        val needles = when (style) {
            FrostStyle.MATTE -> per * 3f * frost
            FrostStyle.AUTO -> per * 2f * frost * smooth(0.8f, 1f, frost)
            else -> 0f
        }
        repeat(needles.toInt()) {
            val (x, y) = nearEdge(g, g.reach * 0.45f)
            val ang = g.rnd.uni(0.0, 2 * PI)
            val len = g.rnd.uni(4.0, 18.0)
            val fade = 1 - smooth(g.reach * 0.5f, g.reach * 1.05f, edge(x, y, w, h))
            val a = 0.7f * fade * g.rnd.uni(0.4, 1.0)
            if (a > 0.012f) out.line(x, y, x + cos(ang) * len, y + sin(ang) * len, a, NEEDLE)
        }
    }

    /**
     * The matte ice under the crystals at ([x], [y]): thick at the edges, fading smoothly to nothing (no cliff);
     * [grain] 0..1 gives it a frosted, grainy look.
     */
    fun haze(x: Float, y: Float, w: Float, h: Float, frost: Float, style: FrostStyle, grain: Float): Float {
        if (frost <= 0.01f) return 0f
        val reach = frost * min(w, h) * 0.62f
        val e = min(min(x, w - x), min(y, h - y))
        val t = ((e - reach * 0.15f) / (reach * 0.8f)).coerceIn(0f, 1f)
        val level = when (style) { FrostStyle.MATTE -> 0.38f; FrostStyle.STARS -> 0.2f; else -> 0.22f }
        return (1 - t * t * (3 - 2 * t)) * level * (0.75f + 0.25f * grain) * (0.4f + 0.6f * frost)
    }
}
