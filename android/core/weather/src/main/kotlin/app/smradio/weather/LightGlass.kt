package app.smradio.weather

import java.util.Random
import kotlin.math.sin

/** The light weather glass: frost or mist in a narrow strip along the edges of the screen, the middle always clear. */
object LightGlass {
    /** how far the strip reaches inwards, dp */
    const val BAND_DP = 48f

    /** how much of the whole glass's strength it has at the very edge */
    const val STRENGTH = 0.18f

    /** 1 at the edge of the [w]×[h] screen → 0 at [BAND_DP] from it, without a visible border. */
    fun edge(x: Float, y: Float, w: Float, h: Float): Float {
        val t = (1f - minOf(x, y, w - x, h - y) / BAND_DP).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }
}

/**
 * The few flakes and drops that fall past the light glass ([w]×[h] dp) from its top to its bottom. They do not lie on
 * it and leave nothing behind; there are so few of them that a text under them is read as before.
 */
class LightFall(private val w: Float, private val h: Float, private val random: Random = Random()) {
    /** [r]: the radius of a flake, half the length of a drop, dp */
    class Bit(val snow: Boolean, x: Float, var y: Float, val r: Float, val pattern: Int, internal val speed: Float, private val phase: Float) {
        private val x0 = x
        internal var s = 0f
        /** a flake sways a little on its way */
        val x get() = if (snow) x0 + 9f * sin(phase + s * 0.8f) else x0
        /** degrees */
        val angle get() = if (snow) phase * 57f + s * 14f else 0f
    }

    private val _bits = ArrayList<Bit>()
    val bits: List<Bit> get() = _bits
    private var nextSnow = 0f
    private var nextRain = 0f

    fun step(dtMs: Long, fall: Fall) {
        // the app was away: they go on from where they were
        val s = (dtMs / 1000f).coerceAtMost(0.1f)
        for (b in _bits) { b.s += s; b.y += b.speed * s }
        _bits.removeAll { it.y - it.r > h }
        nextSnow -= s
        nextRain -= s
        if (fall.snow > 0 && nextSnow <= 0f && _bits.count { it.snow } < few(FLAKES, fall.snow)) {
            nextSnow = uni(1.2f, 4f)
            val r = uni(3f, 5.5f)
            _bits += Bit(true, uni(0f, w), -r, r, random.nextInt(SnowCrystal.PATTERNS), uni(38f, 60f), uni(0f, 6.28f))
        }
        if (fall.rain > 0 && nextRain <= 0f && _bits.count { !it.snow } < few(DROPS, fall.rain)) {
            nextRain = uni(0.15f, 1.1f) / fall.rain.coerceAtLeast(0.25f)
            val r = uni(4f, 8f)
            _bits += Bit(false, uni(0f, w), -r, r, 0, uni(260f, 380f), 0f)
        }
    }

    private fun few(most: Int, part: Float) = (most * part).toInt().coerceAtLeast(1)
    private fun uni(a: Float, b: Float) = a + random.nextFloat() * (b - a)

    private companion object {
        const val FLAKES = 6
        const val DROPS = 5
    }
}
