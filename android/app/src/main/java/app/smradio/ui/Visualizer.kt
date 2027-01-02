package app.smradio.ui

import android.media.AudioManager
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.smradio.playback.dsp.MeterBars
import app.smradio.playback.dsp.MeterScale
import app.smradio.playback.dsp.SpectrumBus
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay

private val PeakColor = Color(0xFFFFFFFF)

/**
 * 80s tape-deck style level meter: segmented bars with falling peak caps.
 * They show what is heard now, on one scale for all songs: docs/CONCEPT.md 8.3, [MeterScale], [MeterBars].
 * The animation loop stops by itself when nothing is playing and all bars have fallen to zero.
 */
@Composable
fun SegmentBars(
    active: Boolean,
    modifier: Modifier = Modifier,
    bars: Int = MeterScale.BANDS,
    segments: Int = 12,
) {
    val meter = remember(bars, segments) { MeterBars(bars, segments) }
    // it is drawn anew only when a segment changes, not with every frame of the screen
    var tick by remember { mutableIntStateOf(0) }
    val sound = LocalContext.current.getSystemService(AudioManager::class.java)

    DisposableEffect(Unit) {
        SpectrumBus.show()
        onDispose { SpectrumBus.hide() }
    }

    LaunchedEffect(active, meter) {
        val bands = FloatArray(MeterScale.BANDS)
        var last = 0L
        var heard = 0L
        var volume = 0f
        var asked = 0L
        suspend fun step() {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0.016f else ((now - last) / 1_000_000_000f).coerceIn(0f, 0.1f)
                last = now
                if (active && now - asked > VOLUME_REST_NS) { asked = now; volume = sound.musicDb() }
                bands.fill(MeterScale.NOTHING)
                if (active) SpectrumBus.levels.heard(heard, AHEAD_US, bands)?.let { heard = it }
                if (meter.step(bands, volume, dt)) tick++
            }
            delay(BARS_REST_MS)
        }
        // silent, it stops when all have fallen
        if (active) endlessly(::step) else while (!meter.still) step()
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
            val lit = meter.lit(b)
            val peakSeg = meter.cap(b)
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

/** The picture is on the screen two or three frames later and stays until the next look: so much of the sound is taken before it is heard. */
private const val AHEAD_US = 35_000L

private const val VOLUME_REST_NS = 500_000_000L

/** How far the volume of the phone lowers the bars; a way out without a volume of its own lowers nothing. */
private fun AudioManager?.musicDb(): Float =
    if (this == null || isVolumeFixed) 0f else MeterScale.volumeDb(getStreamVolume(AudioManager.STREAM_MUSIC), getStreamMaxVolume(AudioManager.STREAM_MUSIC))
