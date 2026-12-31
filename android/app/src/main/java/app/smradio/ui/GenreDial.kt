package app.smradio.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.unit.dp
import app.smradio.R
import app.smradio.debug.DebugLog
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor

internal val LocalDialLight = compositionLocalOf { DialLight.AMBER }

internal val DIAL_HIGH = 74.dp
/** from the edge of the dial to its frame */
internal val DIAL_SIDE = 6.dp

/** The words of the dial with the drum they are printed on; [dp]: pixels in a dp of the dial. */
internal class Dial(val names: List<String>, val turn: DialTurn, val dp: Float, val letters: Float)

/** [scale]: less than one, a small sample of the dial. It opens at [start]. */
@Composable
internal fun rememberDial(names: List<String>, start: Int, scale: Float = 1f): Dial {
    val d = LocalDensity.current
    return remember(names, d.density, d.fontScale, scale) {
        val dp = d.density * scale
        val letters = 18 * dp * d.fontScale.coerceAtMost(1.6f)
        val bold = letters(letters, bold = true)
        Dial(names, DialTurn(DialStrip(names.map { maxOf(60 * dp, bold.measureText(it) + 44 * dp) }), start, dp), dp, letters)
    }
}

private fun letters(size: Float, bold: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    textSize = size
    textAlign = Paint.Align.CENTER
    typeface = Typeface.create(Typeface.MONOSPACE, if (bold) Typeface.BOLD else Typeface.NORMAL)
}

/**
 * The dial of an old receiver with genres instead of frequencies: a drum lying on its side that is turned by the finger
 * under a needle. It clicks at every genre that passes and a little stronger when it stands; only then [onStop] is told.
 * The looks of a video are chosen with it too: [say]: how one of the names is told, [looks]: the log calls it the dial of the looks; [voice]: it is heard, not only felt.
 */
@Composable
internal fun GenreDial(dial: Dial, modifier: Modifier = Modifier, @StringRes say: Int = R.string.dial_say, looks: Boolean = false, voice: DialVoice? = null, onStop: (Int) -> Unit = {}) {
    val turn = dial.turn
    val colors = DialColors.of(ThemePalette.current, LocalDialLight.current)
    val haptic = LocalHapticFeedback.current
    val told by rememberUpdatedState(onStop)
    val clicks = remember(turn, haptic, voice) { DialClicks(turn, haptic, looks, voice) }
    fun stopped() { clicks.stop(dial.names[turn.index]); told(turn.index) }
    LaunchedEffect(turn, clicks) {
        while (true) {
            snapshotFlow { turn.moving }.first { it }
            if (still()) { val stop = turn.jump(); clicks.pass(withFrameNanos { it } / 1_000_000); if (stop) stopped(); continue }
            var last = withFrameNanos { it }
            while (turn.moving) {
                val stop = withFrameNanos { t -> turn.step(((t - last) / 1e9f).coerceIn(0f, 0.04f)).also { last = t } }
                clicks.pass(last / 1_000_000)
                if (stop) stopped()
            }
        }
    }
    val said = stringResource(say, dial.names[turn.index], turn.index + 1, dial.names.size)
    val next = stringResource(R.string.dial_next)
    val before = stringResource(R.string.dial_before)
    Box(
        modifier.fillMaxWidth().height(DIAL_HIGH * (dial.dp / LocalDensity.current.density)).systemGestureExclusion()
            .clearAndSetSemantics {
                contentDescription = said
                customActions = listOf(CustomAccessibilityAction(next) { turn.by(1) }, CustomAccessibilityAction(before) { turn.by(-1) })
            }
            .pointerInput(turn, clicks) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    turn.hold()
                    var moved = down.uptimeMillis
                    fun drag(by: Float, at: Long) { turn.drag(by, (at - moved) / 1000f); moved = at; clicks.pass(at) }
                    val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over -> change.consume(); drag(over, change.uptimeMillis) }
                    if (start == null) {
                        val up = currentEvent.changes.firstOrNull { it.id == down.id }
                        // up without a move is a press; otherwise the list has taken the finger
                        if (up != null && !up.pressed && !up.isConsumed) turn.tap(up.position.x - size.width / 2f, radius(size.width.toFloat(), dial.dp)) else turn.leave(runs = false)
                    } else {
                        horizontalDrag(start.id) { drag(it.positionChange().x, it.uptimeMillis); it.consume() }
                        val up = currentEvent.changes.firstOrNull()?.uptimeMillis ?: moved
                        turn.leave(runs = up - moved < RESTS_MS)
                    }
                }
            },
    ) {
        Spacer(Modifier.fillMaxSize().glass(colors, dial.dp))
        Spacer(Modifier.fillMaxSize().graphicsLayer {}.drum(dial, remember(dial, colors) { DialPictures(dial, colors) }))
        Spacer(Modifier.fillMaxSize().front(colors, dial.dp))
    }
}

/** a finger that has rested so long before it went does not push the drum */
private const val RESTS_MS = 100L

private class DialClicks(private val turn: DialTurn, private val haptic: HapticFeedback, private val looks: Boolean, private val voice: DialVoice?) {
    private val ticks = DrumTicks().also { it.pass(turn.index, false, 0) }
    private var count = 0

    /** [now]: the time of the frame or of the touch */
    fun pass(now: Long) { if (ticks.pass(turn.index, turn.turning, now)) { count++; haptic.performHapticFeedback(DRUM_TICK); voice?.click(stop = false) } }

    fun stop(name: String) {
        haptic.performHapticFeedback(STOP_TICK)
        voice?.click(stop = true)
        DebugLog.i("UI", "${if (looks) "крутилка видов" else "шкала жанров"}: встала на «$name», щелчков по пути $count")
        count = 0
    }
}

private fun radius(width: Float, dp: Float) = (width / 2 - DIAL_SIDE.value * dp).coerceAtLeast(1f)

/** Under the drum: the lit glass. */
private fun Modifier.glass(c: DialColors, dp: Float): Modifier = drawWithCache {
    fun shade(t: Float) = Color(DialColors.mix(c.bg, c.light, t))
    val fill = Brush.verticalGradient(0f to shade(0.06f), 0.5f to shade(0.17f), 1f to shade(0.04f))
    val at = Offset(DIAL_SIDE.value * dp, dp)
    val room = Size((size.width - 12 * dp).coerceAtLeast(0f), (size.height - 2 * dp).coerceAtLeast(0f))
    onDrawBehind { drawRoundRect(fill, at, room, CornerRadius(14 * dp)) }
}

/** Over the drum: the dark at its sides, the frame, the triangle and the needle; they do not move. */
private fun Modifier.front(c: DialColors, dp: Float): Modifier = drawWithCache {
    val side = DIAL_SIDE.value * dp
    fun dark(a: Float) = Color.Black.copy(alpha = a)
    val dim = Brush.horizontalGradient(0f to dark(0.92f), 0.2f to dark(0.25f), 0.5f to dark(0f), 0.8f to dark(0.25f), 1f to dark(0.92f), startX = side, endX = maxOf(size.width - side, side + 1))
    val frame = Color(DialColors.mix(c.bg, c.light, 0.38f))
    val needle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c.needle; setShadowLayer(blur(9f, dp), 0f, 0f, c.needle) }
    val cx = size.width / 2
    val triangle = android.graphics.Path().apply { moveTo(cx - 9 * dp, 0f); lineTo(cx + 9 * dp, 0f); lineTo(cx, 12 * dp); close() }
    onDrawBehind {
        val room = Size((size.width - 2 * side).coerceAtLeast(0f), (size.height - 2 * dp).coerceAtLeast(0f))
        drawRoundRect(dim, Offset(side, dp), room, CornerRadius(14 * dp))
        drawRoundRect(frame, Offset(side + dp / 2, dp * 1.5f), Size((room.width - dp).coerceAtLeast(0f), (room.height - dp).coerceAtLeast(0f)), CornerRadius(14 * dp), style = Stroke(dp))
        drawIntoCanvas {
            it.nativeCanvas.drawRect(cx - dp, size.height - 29 * dp, cx + dp, size.height - 3 * dp, needle)
            it.nativeCanvas.drawPath(triangle, needle)
        }
    }
}

/** The blur of [px] of a web page as the radius Android asks for. */
private fun blur(px: Float, dp: Float) = ((px * dp / 2 - 0.5f) / 0.57735f).coerceAtLeast(0.1f)

/** The whole strip drawn once: as it is seen beside the needle, and lit, as under it. */
private class DialPictures(dial: Dial, private val c: DialColors) {
    private val strip = dial.turn.strip
    /** a very long strip is drawn smaller: the phone takes no picture wider than this */
    val shrink = minOf(1f, 8192 / strip.length)
    val dim = picture(dial, lit = false)
    val lit = picture(dial, lit = true)

    private fun picture(dial: Dial, lit: Boolean): Bitmap {
        val dp = dial.dp
        val h = DIAL_HIGH.value * dp
        val b = Bitmap.createBitmap(ceil(strip.length * shrink).toInt().coerceAtLeast(1), ceil(h * shrink).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(b)
        canvas.scale(shrink, shrink)
        val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (lit) c.needle else DialColors.mix(c.bg, c.marks, 0.62f) }
        val long = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c.needle }
        val words = letters(dial.letters, bold = lit).apply {
            color = if (lit) c.words else DialColors.mix(c.bg, c.words, 0.66f)
            if (lit) setShadowLayer(blur(12f, dp), 0f, 0f, c.light)
        }
        fun mark(x: Float, high: Float) = canvas.drawRect(x - 0.5f * dp, h - 12 * dp - high * dp, x + 0.7f * dp, h - 12 * dp, mark)
        val middle = h / 2 - 5 * dp - (words.ascent() + words.descent()) / 2
        for ((i, name) in dial.names.withIndex()) {
            val n = strip.width[i]
            for (j in 0 until 10) if (j != 5) mark(strip.at[i] - n / 2 + n * j / 10, if (j == 0) 11f else 6f)
            canvas.drawRect(strip.at[i] - dp, h - 28 * dp, strip.at[i] + dp, h - 12 * dp, long)
            canvas.drawText(name, strip.at[i], middle, words)
        }
        // the edge of the last one: the strip is closed into a ring here
        mark(strip.length, 11f)
        return b
    }
}

/** The strip bent round the drum: only its corners are counted for a frame, nothing is written or made anew. */
private fun Modifier.drum(dial: Dial, pictures: DialPictures): Modifier {
    val strip = dial.turn.strip
    val wide = pictures.dim.width / pictures.shrink
    val n = ceil(wide / (4 * dial.dp)).toInt().coerceAtLeast(1)
    val corners = FloatArray((n + 1) * 4)
    val shades = IntArray((n + 1) * 2)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    return drawBehind {
        if (size.width < 40 * dial.dp) return@drawBehind
        val pos = dial.turn.pos
        val r = radius(size.width, dial.dp)
        val cx = size.width / 2
        val half = r * PI.toFloat() / 2
        val here = strip.near(pos)
        val off = strip.off(pos, here)
        val left = cx + DialShape.x(DialShape.turn(-off - strip.width[here] / 2, r), r)
        val right = cx + DialShape.x(DialShape.turn(-off + strip.width[here] / 2, r), r)
        val first = if (strip.wraps) floor((pos - half) / strip.length).toInt() else 0
        val last = if (strip.wraps) floor((pos + half) / strip.length).toInt() else 0
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            for (copy in first..last) {
                for (i in 0..n) {
                    val a = DialShape.turn(wide * i / n + copy * strip.length - pos, r)
                    val x = cx + DialShape.x(a, r)
                    val high = size.height * DialShape.high(a)
                    corners[i * 2] = x
                    corners[i * 2 + 1] = (size.height - high) / 2
                    corners[(n + 1 + i) * 2] = x
                    corners[(n + 1 + i) * 2 + 1] = (size.height + high) / 2
                    val shade = ((DialShape.alpha(a) * 255).toInt() shl 24) or 0xFFFFFF
                    shades[i] = shade
                    shades[n + 1 + i] = shade
                }
                fun part(picture: Bitmap, from: Float, to: Float) {
                    canvas.save()
                    canvas.clipRect(from, 0f, to, size.height)
                    canvas.drawBitmapMesh(picture, n, 1, corners, 0, shades, 0, paint)
                    canvas.restore()
                }
                part(pictures.dim, 0f, left)
                part(pictures.dim, right, size.width)
                part(pictures.lit, left, right)
            }
        }
    }
}
