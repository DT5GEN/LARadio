package app.smradio.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** The light of the genre dial in the green theme; the other themes give it their own colour. */
enum class DialLight {
    AMBER, GREEN;

    companion object {
        fun of(name: String?): DialLight = entries.firstOrNull { it.name == name } ?: AMBER
    }
}

/** The colours of the dial, ARGB: the light behind it, the marks, the words, the glass, the needle. */
internal data class DialColors(val light: Int, val marks: Int, val words: Int, val bg: Int, val needle: Int) {
    companion object {
        fun of(palette: UiPalette, light: DialLight): DialColors {
            val lit = palette.lit.toInt()
            val sand = palette.sand.toInt()
            val bg = palette.bg.toInt()
            return when (palette) {
                UiPalette.GREEN -> if (light == DialLight.AMBER) DialColors(sand, lit, PALE, bg, sand) else DialColors(lit, sand, lit, bg, sand)
                UiPalette.BLUE -> DialColors(lit, sand, lit, bg, sand)
                UiPalette.RED -> DialColors(lit, sand, 0xFFFF7A88.toInt(), bg, sand)
                UiPalette.AMBER -> DialColors(lit, sand, PALE, bg, sand)
            }
        }

        /** the words of an amber light */
        private const val PALE = 0xFFFFD98A.toInt()

        /** [b] laid over [a] by [t], each channel by itself. */
        fun mix(a: Int, b: Int, t: Float): Int {
            fun part(shift: Int): Int { val x = (a shr shift) and 0xFF; return (x + (((b shr shift) and 0xFF) - x) * t).roundToInt() shl shift }
            return 0xFF000000.toInt() or part(16) or part(8) or part(0)
        }
    }
}

/** The genres one after another round the drum, in pixels: how wide each one is and where its middle is. */
internal class DialStrip(widths: List<Float>) {
    val width: FloatArray = widths.toFloatArray()
    val length: Float = width.sum()
    val at: FloatArray = FloatArray(width.size).also { var from = 0f; for (i in it.indices) { it[i] = from + width[i] / 2; from += width[i] } }

    /** a few genres do not go round: they would be seen twice */
    val wraps: Boolean = width.size > 3

    /** How far [pos] is behind the middle of [i], the short way round. */
    fun off(pos: Float, i: Int): Float = (pos - at[i]).let { if (wraps) (it + length / 2).mod(length) - length / 2 else it }

    /** The genre whose middle is the nearest to [pos]. */
    fun near(pos: Float): Int {
        var best = 0
        for (i in 1 until at.size) if (abs(off(pos, i)) < abs(off(pos, best))) best = i
        return best
    }
}

/** The drum seen from the front: what is [s] pixels away from the needle along its side, on a drum of the radius [r]. */
internal object DialShape {
    /** the side of the drum is seen no further than this */
    private const val RIM = 0.995f
    private val EDGE = asin(RIM)

    fun turn(s: Float, r: Float): Float = (s / r).coerceIn(-EDGE, EDGE)
    /** from the middle of the dial */
    fun x(turn: Float, r: Float): Float = r * sin(turn)
    fun high(turn: Float): Float = 0.80f + 0.20f * cos(turn)
    fun alpha(turn: Float): Float = cos(turn).coerceAtLeast(0f).pow(0.8f).coerceAtLeast(0.05f)
    /** How far along the side of the drum the place [x] of the glass is. */
    fun along(x: Float, r: Float): Float = asin((x / r).coerceIn(-0.98f, 0.98f)) * r
}

/**
 * The drum under the finger: it turns, runs on by itself and stands exactly at a genre. [dp]: pixels in a dp.
 * The clock of its frames is outside: [step] while [moving].
 */
internal class DialTurn(val strip: DialStrip, start: Int, private val dp: Float) {
    /** the place of the strip under the needle */
    var pos by mutableFloatStateOf(strip.at[start])
        private set

    /** let go and not standing yet: it wants frames */
    var moving by mutableStateOf(false)
        private set

    /** the listener has turned it and it has not stopped yet */
    var turning by mutableStateOf(false)
        private set
    private var speed = 0f
    private var aim: Float? = null

    val index: Int get() = strip.near(pos)

    /** A finger lies on it: it stands. */
    fun hold() { moving = false; speed = 0f; aim = null }

    fun drag(by: Float, seconds: Float) {
        turning = true
        pos = within(pos - by)
        if (seconds > 0) speed = speed * 0.5f - by / seconds * 0.5f
    }

    /** The finger has gone; [runs]: it was moving until then. */
    fun leave(runs: Boolean) { if (!runs) speed = 0f; moving = true }

    /** A press [x] pixels from the needle brings the genre there under it. */
    fun tap(x: Float, r: Float) = bring(strip.near(within(pos + DialShape.along(x, r))))

    /** The next genre or the one before; false: there is none. */
    fun by(n: Int): Boolean {
        val i = if (strip.wraps) (index + n).mod(strip.at.size) else index + n
        if (i !in strip.at.indices) return false
        bring(i)
        return true
    }

    private fun bring(i: Int) {
        speed = 0f
        val off = strip.off(pos, i)
        if (abs(off) > NEAR * dp) turning = true
        aim = pos - off
        moving = true
    }

    /** Stands at [i] at once: the screen has opened or something else has changed the genre. */
    fun put(i: Int) { hold(); turning = false; pos = strip.at[i] }

    /** A frame [s] seconds after the one before. True: it was turned and has just stopped. */
    fun step(s: Float): Boolean {
        aim?.let { to ->
            val left = to - pos
            pos += left * minOf(1f, s * 9)
            return abs(left) < NEAR * dp && stop()
        }
        if (abs(speed) > SLOW * dp) {
            val next = pos + speed * s
            pos = within(next)
            speed = if (pos == next) speed * exp(-2.8f * s) else 0f
            return false
        }
        val off = strip.off(pos, index)
        if (abs(off) <= NEAR * dp) return stop()
        aim = pos - off
        return false
    }

    /** Without the way there: the animations are off. */
    fun jump(): Boolean { aim?.let { pos = it }; return stop() }

    private fun stop(): Boolean {
        val was = turning
        put(index)
        return was
    }

    private fun within(p: Float) = if (strip.wraps) p else p.coerceIn(strip.at.first(), strip.at.last())

    private companion object {
        const val NEAR = 0.3f
        const val SLOW = 45f
    }
}
