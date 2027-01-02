package app.smradio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.smradio.playback.dsp.SpectrumBus
import androidx.compose.runtime.withFrameNanos
import kotlin.math.ceil
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.pow

private val PeakColor = Color(0xFFFFFFFF)

/**
 * 80s tape-deck style level meter: segmented bars with falling peak caps.
 * Behaviour follows docs/CONCEPT.md 8.3 (fast attack, slow release, peak hold 0.6 s, top 2 segments "hot").
 * The animation loop stops by itself when nothing is playing and all bars have fallen to zero.
 */
@Composable
fun SegmentBars(
    active: Boolean,
    modifier: Modifier = Modifier,
    bars: Int = SpectrumBus.BARS,
    segments: Int = 12,
) {
    val level = remember { FloatArray(bars) }
    val peak = remember { FloatArray(bars) }
    val holdLeft = remember { FloatArray(bars) }
    // what is lit now: it is drawn anew only when a segment changes, not with every frame of the screen
    val shown = remember { IntArray(bars * 2) }
    var tick by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        SpectrumBus.uiVisible = true
        onDispose { SpectrumBus.uiVisible = false }
    }

    LaunchedEffect(active) {
        var last = 0L
        suspend fun step() { withFrameNanos { now ->
                val dt = if (last == 0L) 0.016f else ((now - last) / 1_000_000_000f).coerceIn(0f, 0.1f)
                last = now
                val input = if (active) SpectrumBus.latest else null
                for (i in 0 until bars) {
                    // fewer bars than bands: each shows the loudest of its bands
                    var target = 0f
                    if (input != null) for (b in i * input.size / bars until maxOf((i + 1) * input.size / bars, i * input.size / bars + 1)) target = max(target, input[b])
                    level[i] =
                        if (target > level[i]) level[i] + (target - level[i]) * attack(dt)
                        else max(target, level[i] - 1.5f * dt)
                    if (level[i] >= peak[i]) {
                        peak[i] = level[i]
                        holdLeft[i] = 0.6f
                    } else if (holdLeft[i] > 0f) {
                        holdLeft[i] -= dt
                    } else {
                        peak[i] = max(level[i], peak[i] - 0.85f * dt)
                    }
                }
                if (litNow(level, peak, segments, shown)) tick++
            }
            delay(BARS_REST_MS)
        }
        // silent, it stops when all have fallen
        if (active) endlessly(::step) else while (level.any { it > 0.001f } || peak.any { it > 0.001f } || shown.any { it > 0 }) step()
    }

    // a layer of its own: otherwise the whole screen would be drawn anew with every move of the bars
    Canvas(modifier.graphicsLayer()) {
        @Suppress("UNUSED_VARIABLE") val redraw = tick // reading the state schedules a redraw
        val gap = 2.dp.toPx()
        val low = 1.25.dp.toPx()
        val barW = (size.width - gap * (bars - 1)) / bars
        val segH = (size.height - low * (segments - 1)) / segments
        val corner = CornerRadius(0.75.dp.toPx())
        for (b in 0 until bars) {
            val x = b * (barW + gap)
            val lit = shown[b * 2]
            val peakSeg = shown[b * 2 + 1]
            for (s in 0 until segments) {
                val y = size.height - (s + 1) * segH - s * low
                val color = when {
                    s < lit -> when {
                        s >= segments - 2 -> Hot
                        s >= segments * 2 / 3 -> Sand
                        else -> Lit
                    }
                    peakSeg > lit && s == peakSeg - 1 -> PeakColor
                    else -> Dim.copy(alpha = 0.55f)
                }
                drawRoundRect(color, Offset(x, y), Size(barW, segH), corner)
            }
        }
    }
}

/** Whole segments are lit: about thirty looks a second are enough, on a screen of 120 too. */
private const val BARS_REST_MS = 25L

/** How much of the way up a bar goes in [dt] seconds: six tenths of it in a frame of a screen of 120. */
internal fun attack(dt: Float): Float = 1 - 0.4f.pow(dt * 120)

/** Counts the lit segments and the caps into [shown], in turn for each bar; true: something is another one than before. */
internal fun litNow(level: FloatArray, peak: FloatArray, segments: Int, shown: IntArray): Boolean {
    var changed = false
    for (i in level.indices) {
        val lit = ceil(level[i] * segments).toInt().coerceIn(0, segments)
        val cap = ceil(peak[i] * segments).toInt().coerceIn(0, segments)
        if (shown[i * 2] != lit || shown[i * 2 + 1] != cap) { shown[i * 2] = lit; shown[i * 2 + 1] = cap; changed = true }
    }
    return changed
}
