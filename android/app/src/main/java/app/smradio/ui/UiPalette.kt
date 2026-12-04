package app.smradio.ui

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The colour of the whole interface (D-126, experimental, hidden menu): the text, the panels, the equaliser bars,
 * the chips. The main colour changes; the accents stay different from it (the bars are main / accent / hot, a
 * recording is marked with [error]), so the screen does not melt into one colour. Plain Kotlin, ARGB values;
 * Theme.kt turns them into Compose colours.
 */
enum class UiPalette(
    val bg: Long,
    val panel: Long,
    val panel2: Long,
    val text: Long,
    val muted: Long,
    val line: Long,
    val lit: Long,
    val dim: Long,
    val sand: Long,
    val hot: Long,
    val error: Long,
) {
    /** the phosphor green the app was made with */
    GREEN(0xFF020904, 0xFF06140A, 0xFF0A1D10, 0xFFC8FFD4, 0xFF5FBF7A, 0xFF14401F, 0xFF39FF6A, 0xFF0F4A22, 0xFFFFB000, 0xFFFFE066, 0xFFFF5A4D),
    /** an amber monitor: orange accents, pale yellow peaks */
    AMBER(0xFF0A0602, 0xFF170E04, 0xFF201406, 0xFFFFE6BF, 0xFFC8903F, 0xFF4A3010, 0xFFFFB238, 0xFF4F3410, 0xFFFF6A2B, 0xFFFFF0B0, 0xFFFF4D4D),
    /** cold blue with amber accents */
    BLUE(0xFF02060B, 0xFF061019, 0xFF0A1824, 0xFFCDEFFF, 0xFF5FA8C8, 0xFF123A52, 0xFF5AD7FF, 0xFF0F3A52, 0xFFFFB000, 0xFFFFE066, 0xFFFF5A4D),
    /** red; a recording is marked white-hot instead of red */
    RED(0xFF0B0203, 0xFF18070A, 0xFF220A0E, 0xFFFFD9DC, 0xFFD0707A, 0xFF4A1419, 0xFFFF5566, 0xFF4F1218, 0xFFFFB000, 0xFFFFE066, 0xFFFFF2F2);

    companion object {
        fun of(name: String?): UiPalette = entries.firstOrNull { it.name == name } ?: GREEN

        /** WCAG contrast ratio of two ARGB colours (1..21) */
        fun contrast(a: Long, b: Long): Double {
            val la = luminance(a)
            val lb = luminance(b)
            return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
        }

        /** two colours a reader tells apart: a different hue, or clearly lighter / darker */
        fun differ(a: Long, b: Long): Boolean = hueDistance(a, b) >= 15.0 || contrast(a, b) >= 1.3

        private fun channels(c: Long) = doubleArrayOf(((c shr 16) and 0xFF) / 255.0, ((c shr 8) and 0xFF) / 255.0, (c and 0xFF) / 255.0)

        private fun luminance(c: Long): Double {
            val (r, g, b) = channels(c).map { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
            return 0.2126 * r + 0.7152 * g + 0.0722 * b
        }

        private fun hue(c: Long): Double {
            val (r, g, b) = channels(c).toList()
            val mx = maxOf(r, g, b)
            val d = mx - minOf(r, g, b)
            if (d == 0.0) return 0.0
            val h = when (mx) {
                r -> ((g - b) / d).mod(6.0)
                g -> (b - r) / d + 2
                else -> (r - g) / d + 4
            }
            return h * 60
        }

        private fun hueDistance(a: Long, b: Long): Double {
            val d = abs(hue(a) - hue(b))
            return min(d, 360 - d)
        }
    }
}
