package app.smradio.ui

import android.animation.ValueAnimator
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.InfiniteAnimationPolicy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay

/** What the light over ▶ says about the air. Red belongs to the recording alone. */
internal enum class AirLed(/** how long it is lit and dark in turn, in ms; empty: it does not blink */ val blinks: List<Int> = emptyList()) {
    OFF, PLAYS, WAITS, CONNECTS(listOf(700, 700)), SILENT(listOf(130, 130, 130, 1_200));

    val color: Color? get() = when (this) { OFF -> null; PLAYS -> Lit; else -> LED_AMBER }

    companion object {
        fun of(ui: PlayerUi): AirLed = when {
            ui.stationId == null || ui.off -> OFF
            ui.failed || ui.offline -> SILENT
            ui.reconnecting || ui.buffering -> CONNECTS
            behind(ui) || !ui.isPlaying -> WAITS
            else -> PLAYS
        }
    }
}

/** The amber of the lights is the same in every palette: in the amber one the usual accent is nearly red. */
private val LED_AMBER = Color(0xFFFFB000)
internal val LED_RED = Color(0xFFFF5A4D)

/** Lit now, by [AirLed.blinks]. Asleep while the screen is not seen; steady when the animations of the phone are off. */
@Composable
internal fun blinking(blinks: List<Int>): State<Boolean> {
    val lit = remember(blinks) { mutableStateOf(true) }
    val onScreen = LocalOnScreen.current
    LaunchedEffect(blinks) {
        if (blinks.isEmpty() || !ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        endlessly { for ((i, ms) in blinks.withIndex()) {
            onScreen.awaitOnScreen()
            lit.value = i % 2 == 0
            delay(ms.toLong())
        } }
    }
    return lit
}

/**
 * REC was pressed and nothing is recorded ([at], by the clock of the phone since it was started): three flashes of a quarter of
 * a second, lit and dark in turn. Null: no flash now. With the animations of the phone off it is lit for as long.
 */
@Composable
internal fun refusalFlash(at: Long?): State<Boolean?> {
    val lit = remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(at) {
        lit.value = null
        // the phone was turned: what has been shown is not shown again
        if (at == null || SystemClock.uptimeMillis() - at > FLASHES * 2 * FLASH_MS) return@LaunchedEffect
        try {
            if (!ValueAnimator.areAnimatorsEnabled()) { lit.value = true; delay(FLASHES * 2 * FLASH_MS) }
            else repeat(FLASHES) { lit.value = true; delay(FLASH_MS); lit.value = false; delay(FLASH_MS) }
        } finally { lit.value = null }
    }
    return lit
}

private const val FLASHES = 3
private const val FLASH_MS = 250L

/** Again and again while it is on the screen; a test that waits for the screen to rest does not wait for it. */
internal suspend fun endlessly(turn: suspend () -> Unit) {
    val policy = currentCoroutineContext()[InfiniteAnimationPolicy]
    if (policy == null) while (true) turn() else policy.onInfiniteOperation { while (true) turn() }
}

/** A small square light, a little scratched and not too bright. [color] null: it is dark, [dark] is what its glass is. */
@Composable
internal fun LedLamp(color: Color?, modifier: Modifier = Modifier, dark: Color = Lit, blinks: List<Int> = emptyList(), tag: String = "led", small: Boolean = false) {
    val lit = blinking(blinks)
    Box(modifier.size(if (small) 11.dp else LED_WIDE, if (small) 7.dp else LED_HIGH).testTag(tag).drawBehind { glass(lerp(Color.Black, dark, 0.2f), false) }) {
        // only this layer changes when it blinks
        if (color != null) Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (lit.value) 1f else 0f }.drawBehind { glass(color, true) })
    }
}

private fun DrawScope.glass(color: Color, on: Boolean) {
    val dp = 1.dp.toPx()
    if (on) for (i in 1..3) drawRoundRect(color.copy(alpha = 0.07f), Offset(-i * 1.5f * dp, -i * 1.5f * dp), Size(size.width + i * 3 * dp, size.height + i * 3 * dp), CornerRadius((1 + i) * dp))
    drawRoundRect(lerp(color, Color.Black, 0.75f), size = size, cornerRadius = CornerRadius(1.5f * dp))
    val inner = Size(size.width - 2 * dp, size.height - 2 * dp)
    drawRoundRect(if (on) lerp(color, Color.Black, 0.14f) else color, Offset(dp, dp), inner, CornerRadius(dp))
    for ((a, b) in SCRATCHES) drawLine(Color.White.copy(alpha = if (on) 0.4f else 0.16f), Offset(dp + inner.width * a, dp + inner.height * 0.25f), Offset(dp + inner.width * b, dp + inner.height * 0.85f), 0.6f * dp)
}

private val SCRATCHES = listOf(0.25f to 0.55f, 0.55f to 0.8f)
internal val LED_WIDE = 16.dp
internal val LED_HIGH = 9.dp
