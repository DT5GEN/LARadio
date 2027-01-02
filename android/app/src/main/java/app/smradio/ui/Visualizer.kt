package app.smradio.ui

import android.media.AudioManager
import android.os.PowerManager
import android.os.SystemClock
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
    /** between two looks; a multiple of [FrameGrid.MS] */
    restMs: Long = BARS_REST_MS,
) {
    val meter = remember(bars, segments) { MeterBars(bars, segments) }
    // it is drawn anew only when a segment changes, not with every frame of the screen
    var tick by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val sound = remember(context) { context.getSystemService(AudioManager::class.java) }
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }

    DisposableEffect(Unit) {
        SpectrumBus.show()
        onDispose { SpectrumBus.hide() }
    }

    LaunchedEffect(active, meter) {
        val bands = FloatArray(MeterScale.BANDS)
        var rest = restMs
        var last = 0L
        var heard = 0L
        var volume = 0f
        var asked = -ASK_REST_MS
        // no frame is asked for until another segment is lit
        suspend fun step() {
            FrameGrid.rest(rest)
            val now = SystemClock.uptimeMillis()
            val dt = (now - last).coerceIn(rest / 2, 100) / 1000f
            last = now
            if (active && now - asked >= ASK_REST_MS) {
                asked = now
                volume = sound.musicDb()
                rest = if (power?.isPowerSaveMode == true) SAVING_MS else restMs
            }
            bands.fill(MeterScale.NOTHING)
            if (active) SpectrumBus.levels.heard(heard, SHOWN_LATER_US + rest * 500, bands)?.let { heard = it }
            if (meter.step(bands, volume, dt)) tick++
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

/** Whole segments are lit: some twenty looks a second are enough, no beat is missed between them. */
private const val BARS_REST_MS = 2 * FrameGrid.MS

/** The small bars on its side: fifteen, in the frames of the old screen. */
internal const val SIDE_BARS_REST_MS = 3 * FrameGrid.MS

/** the phone saves its battery */
private const val SAVING_MS = 5 * FrameGrid.MS

/** the picture is on the screen two or three frames later, and it stays until the next look: half of that is added */
private const val SHOWN_LATER_US = 20_000L

private const val ASK_REST_MS = 500L

/** How far the volume of the phone lowers the bars; a way out without a volume of its own lowers nothing. */
private fun AudioManager?.musicDb(): Float =
    if (this == null || isVolumeFixed) 0f else MeterScale.volumeDb(getStreamVolume(AudioManager.STREAM_MUSIC), getStreamMaxVolume(AudioManager.STREAM_MUSIC))
