package app.smradio.playback.dsp

import kotlin.math.max
import kotlin.math.min

/** How the bars move: up at once, down a whole bar in half a second, a white cap stays half a second over them and falls. */
class MeterBars(val bars: Int, private val segments: Int) {
    private val level = FloatArray(bars)
    private val cap = FloatArray(bars)
    private val hold = FloatArray(bars)
    private val shown = IntArray(bars * 2)

    fun lit(bar: Int) = shown[bar * 2]
    fun cap(bar: Int) = shown[bar * 2 + 1]

    /** nothing is lit any more */
    val still: Boolean get() = shown.all { it == 0 }

    /** [dt] seconds have gone, [bands] sounded; true: another segment is lit than before. */
    fun step(bands: FloatArray, volumeDb: Float, dt: Float): Boolean {
        var changed = false
        val over = volumeDb - if (bars < bands.size) MeterScale.PAIR_DB else 0f
        for (i in 0 until bars) {
            // fewer bars than bands: each shows the loudest of its bands
            var loud = MeterScale.NOTHING
            for (b in i * bands.size / bars until max((i + 1) * bands.size / bars, i * bands.size / bars + 1)) loud = max(loud, bands[b])
            level[i] = max(min(loud + over, MeterScale.FULL_DB), level[i] - MeterScale.FALL_DB_S * dt).coerceAtLeast(0f)
            if (level[i] >= cap[i]) { cap[i] = level[i]; hold[i] = HOLD_S }
            else if (hold[i] > 0f) hold[i] -= dt
            else cap[i] = max(level[i], cap[i] - CAP_DB_S * dt)
            val lit = MeterScale.lit(level[i], segments)
            val top = MeterScale.lit(cap[i], segments)
            if (shown[i * 2] != lit || shown[i * 2 + 1] != top) { shown[i * 2] = lit; shown[i * 2 + 1] = top; changed = true }
        }
        return changed
    }

    private companion object {
        const val HOLD_S = 0.5f
        const val CAP_DB_S = 24f
    }
}
