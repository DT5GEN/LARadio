package app.smradio.ui

import kotlin.math.pow
import kotlin.random.Random

/**
 * Hidden controls crumble into pixels (like a deleted message in Telegram): every lit pixel of them waits for its
 * turn — the turn sweeps from left to right — then flies off up ([up]) or down, drifts a little sideways and fades.
 * Positions are pixels of the screen, [dp] is one dp in pixels; times are milliseconds of the frame clock.
 */
class DustCloud(
    private val x: FloatArray,
    private val y: FloatArray,
    private val colors: IntArray,
    private val up: Boolean,
    private val dp: Float,
    seed: Long = 7,
) {
    private val waitMs = LongArray(x.size)
    private val vx = FloatArray(x.size)
    private val vy = FloatArray(x.size)
    private var startMs = -1L

    init {
        val random = Random(seed)
        val left = x.minOrNull() ?: 0f
        val span = ((x.maxOrNull() ?: 0f) - left).coerceAtLeast(1f)
        for (i in x.indices) {
            waitMs[i] = ((x[i] - left) / span * SWEEP_MS + random.nextFloat() * JITTER_MS).toLong()
            vx[i] = (random.nextFloat() - 0.5f) * SIDEWAYS * dp
            vy[i] = (SPEED_MIN + random.nextFloat() * SPEED_SPREAD) * dp
        }
    }

    /** the first frame after the cloud was made */
    fun start(nowMs: Long) {
        if (startMs < 0) startMs = nowMs
    }

    fun alive(nowMs: Long) = startMs < 0 || nowMs - startMs < TOTAL_MS

    /** every pixel still to be seen: where, how bright (0..1), its colour (ARGB) */
    fun forEach(nowMs: Long, draw: (x: Float, y: Float, alpha: Float, color: Int) -> Unit) {
        if (!alive(nowMs)) return
        val since = if (startMs < 0) 0L else nowMs - startMs
        val dir = if (up) -1f else 1f
        for (i in x.indices) {
            val t = since - waitMs[i]
            if (t <= 0) {
                draw(x[i], y[i], 1f, colors[i])
                continue
            }
            if (t >= LIFE_MS) continue
            val s = t / 1000f
            draw(x[i] + vx[i] * s, y[i] + dir * (vy[i] * s + 0.5f * PULL * dp * s * s), (1f - t.toFloat() / LIFE_MS).pow(1.6f), colors[i])
        }
    }

    companion object {
        private const val SWEEP_MS = 260L
        private const val JITTER_MS = 60L
        private const val LIFE_MS = 640L
        const val TOTAL_MS = SWEEP_MS + JITTER_MS + LIFE_MS

        /** dp per second */
        private const val SIDEWAYS = 70f
        private const val SPEED_MIN = 40f
        private const val SPEED_SPREAD = 130f

        /** dp per second squared: the dust speeds up as it goes */
        private const val PULL = 260f
    }
}
