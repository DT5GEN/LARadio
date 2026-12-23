package app.smradio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.GestureCancellationException
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.playback.dsp.EqPreset
import app.smradio.playback.dsp.EqState
import kotlin.math.roundToInt

private const val RANGE_DB = 12f
private val BANDS = listOf("160" to R.string.eq_band_bass, "400" to R.string.eq_band_low, "1.1k" to R.string.eq_band_middle, "3k" to R.string.eq_band_voice, "6.5k" to R.string.eq_band_treble)

private val PRESETS = listOf(
    R.string.eq_preset_flat to EqPreset.FLAT,
    R.string.eq_preset_less_bass to EqPreset.LESS_BASS,
    R.string.eq_preset_more_bass to EqPreset.MORE_BASS,
    R.string.eq_preset_car to EqPreset.CAR,
    R.string.eq_preset_voice to EqPreset.VOICE,
    R.string.eq_preset_treble to EqPreset.TREBLE,
)

@Composable
fun EqScreen(state: EqState, onChange: (enabled: Boolean, gains: List<Float>) -> Unit, onBack: () -> Unit, onCompare: (Boolean) -> Unit = {}) {
    val switch: @Composable () -> Unit = {
        val shape = RoundedCornerShape(10.dp)
        Text(
            if (state.enabled) stringResource(R.string.eq_on) else stringResource(R.string.eq_off),
            color = if (state.enabled) Lit else Muted, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(shape)
                .border(BorderStroke(1.dp, if (state.enabled) Lit else Line), shape)
                .clickable { onChange(!state.enabled, state.gains) }
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
    HeadedScreen(stringResource(R.string.eq_title), onBack, end = switch) {
        // on the side and on a small phone the lower part is reached by scrolling
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            ScrolledTitle(stringResource(R.string.eq_title))
            Text(stringResource(R.string.eq_subtitle), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp)

            Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                for ((i, band) in BANDS.withIndex()) {
                    Fader(
                        value = state.gains[i],
                        label = band.first,
                        word = stringResource(band.second),
                        enabled = state.enabled,
                        onValue = { v -> onChange(state.enabled, state.gains.toMutableList().also { it[i] = v }) },
                    )
                }
            }

            Text(stringResource(R.string.eq_presets), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((name, preset) in PRESETS) {
                    val gains = preset.gains
                    val active = state.gains == gains
                    val shape = RoundedCornerShape(10.dp)
                    Text(
                        stringResource(name), color = if (active) Bg else TextMain, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                        modifier = Modifier
                            .clip(shape)
                            .background(if (active) Lit else Panel2)
                            .border(BorderStroke(1.dp, if (active) Lit else Line), shape)
                            .clickable { onChange(true, gains) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    )
                }
            }
            CompareButton(state.works, onCompare)
        }
    }
}

/** Held: the sound as it is without the equalizer, to hear what the faders do. */
@Composable
private fun CompareButton(works: Boolean, onCompare: (Boolean) -> Unit) {
    val compare by rememberUpdatedState(onCompare)
    var held by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    // the screen is left with the finger still down: the equalizer comes back
    DisposableEffect(Unit) { onDispose { if (held) compare(false) } }
    Text(
        stringResource(R.string.eq_compare), color = if (held) Bg else if (works) Sand else Muted, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp,
        modifier = Modifier
            .padding(top = 20.dp)
            .clip(shape)
            .background(if (held) Sand else Panel2)
            .border(BorderStroke(1.dp, if (held) Sand else Line), shape)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    held = true
                    compare(true)
                    try { awaitRelease() } catch (_: GestureCancellationException) { } finally { held = false; compare(false) }
                })
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
    )
    Text(stringResource(R.string.eq_compare_hint), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun Fader(value: Float, label: String, word: String, enabled: Boolean, onValue: (Float) -> Unit) {
    val currentOnValue by rememberUpdatedState(onValue)
    val accent = if (enabled) Lit else Muted
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "%+.1f".format(value), color = accent, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(6.dp))
        Canvas(
            Modifier
                .width(56.dp)
                .height(240.dp)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { currentOnValue(0f) },
                        onTap = { currentOnValue(yToGain(it.y, size.height.toFloat())) },
                    )
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, _ ->
                        currentOnValue(yToGain(change.position.y, size.height.toFloat()))
                        change.consume()
                    }
                }
        ) {
            val knobH = 20.dp.toPx()
            val trackTop = knobH / 2
            val trackH = size.height - knobH
            val cx = size.width / 2
            fun yOf(db: Float) = trackTop + (RANGE_DB - db) / (2 * RANGE_DB) * trackH
            // scale marks every 3 dB
            var db = -RANGE_DB
            while (db <= RANGE_DB + 0.01f) {
                val major = db == 0f
                val half = if (major) 16.dp.toPx() else 8.dp.toPx()
                drawLine(if (major) Muted else Line, Offset(cx - half, yOf(db)), Offset(cx + half, yOf(db)), strokeWidth = if (major) 2.dp.toPx() else 1.dp.toPx())
                db += 3f
            }
            // track + filled part between 0 dB and the knob
            drawRoundRect(Line, Offset(cx - 2.dp.toPx(), trackTop), Size(4.dp.toPx(), trackH), CornerRadius(2.dp.toPx()))
            val y0 = yOf(0f)
            val yv = yOf(value)
            drawRoundRect(accent.copy(alpha = 0.55f), Offset(cx - 2.dp.toPx(), minOf(y0, yv)), Size(4.dp.toPx(), kotlin.math.abs(yv - y0)), CornerRadius(2.dp.toPx()))
            // knob
            drawRoundRect(Panel2, Offset(cx - 22.dp.toPx(), yv - knobH / 2), Size(44.dp.toPx(), knobH), CornerRadius(4.dp.toPx()))
            drawRoundRect(accent, Offset(cx - 22.dp.toPx(), yv - knobH / 2), Size(44.dp.toPx(), knobH), CornerRadius(4.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            drawLine(accent, Offset(cx - 14.dp.toPx(), yv), Offset(cx + 14.dp.toPx(), yv), strokeWidth = 2.dp.toPx())
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = TextMain, fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(word, color = Muted, fontFamily = FontFamily.Monospace, fontSize = 10.sp, maxLines = 1, softWrap = false)
    }
}

/** Touch position -> gain in dB (snapped to 0.5 dB). The knob travels between its half-height margins. */
private fun yToGain(y: Float, height: Float): Float {
    val knobMargin = height * (10f / 240f)
    val fraction = ((y - knobMargin) / (height - 2 * knobMargin)).coerceIn(0f, 1f)
    val db = RANGE_DB - fraction * 2 * RANGE_DB
    return (db * 2).roundToInt() / 2f
}
