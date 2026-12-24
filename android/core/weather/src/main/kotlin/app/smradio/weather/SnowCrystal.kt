package app.smradio.weather

import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Six-armed crystals of radius 1, a few different ones; melting they get shorter from the tips. */
object SnowCrystal {
    /** more than there are flakes at once: no two are alike */
    const val PATTERNS = 15

    private class Line(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val width: Float)

    private val crystals = List(PATTERNS) { p ->
        val rnd = Random(p * 31L + 5)
        fun uni(a: Float, b: Float) = a + rnd.nextFloat() * (b - a)
        val twigs = listOf(0.28f, 0.46f, 0.64f, 0.80f).filterIndexed { i, _ -> i != p % 5 }.map { it to uni(0.20f, 0.42f) * (1.15f - it) }
        val tip = if (p % 3 == 1) 0.12f else 0f
        buildList {
            for (k in 0 until 6) {
                val a = (k * PI / 3).toFloat()
                val dx = cos(a); val dy = sin(a)
                add(Line(0f, 0f, dx, dy, 0.075f))
                for ((t, l) in twigs + if (tip > 0) listOf(0.93f to tip) else emptyList()) for (s in listOf(-1, 1)) {
                    val b = a + (s * PI / 3).toFloat()
                    add(Line(dx * t, dy * t, dx * t + cos(b) * l, dy * t + sin(b) * l, 0.05f))
                }
            }
        }
    }

    /** The lines of the crystal [pattern] at [melt] 0..1: what is further from the middle than it has melted is gone. */
    fun draw(pattern: Int, melt: Float, line: (x0: Float, y0: Float, x1: Float, y1: Float, width: Float) -> Unit) {
        val keep = (1.12f * (1f - melt)).coerceAtLeast(0f)
        for (l in crystals[pattern % PATTERNS]) {
            val near = hypot(l.x0, l.y0)
            val far = hypot(l.x1, l.y1)
            if (near >= keep) continue
            val t = if (far <= keep) 1f else (keep - near) / (far - near)
            line(l.x0, l.y0, l.x0 + (l.x1 - l.x0) * t, l.y0 + (l.y1 - l.y0) * t, l.width * (1f + 1.2f * melt))
        }
    }
}
