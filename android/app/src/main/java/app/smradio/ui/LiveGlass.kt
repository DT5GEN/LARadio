package app.smradio.ui

import android.animation.ValueAnimator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize
import app.smradio.debug.DebugLog
import app.smradio.weather.GlassTouch
import app.smradio.weather.LiveDrops
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** What lives on the weather glass while the app is used: marks of the finger ([GlassTouch]) and drops ([LiveDrops]). */
internal class LiveGlass(w: Float, h: Float) {
    val touch = GlassTouch(w, h)
    val drops = LiveDrops(w, h)

    /** read while drawing: a new value redraws the glass */
    var tick by mutableIntStateOf(0)
    var finger by mutableStateOf(false)
    var mask: ImageBitmap? = null
    var marksChanged = false
    var frost = 0f
    var fog = 0f
}

/**
 * Runs [live] while the glass is [shown] and the app is on screen: up to 30 frames a second while a finger is on the
 * glass or a drop runs, otherwise a step a second. With the system's animations off the drops stay still.
 */
@Composable
internal fun LiveGlassFrames(live: LiveGlass, shown: Boolean, frost: Float, fog: Float) {
    val frostNow by rememberUpdatedState(frost)
    val fogNow by rememberUpdatedState(fog)
    val onScreen = LocalOnScreen.current
    val animated = remember { ValueAnimator.areAnimatorsEnabled() }
    LaunchedEffect(live, shown) {
        if (!shown) return@LaunchedEffect
        var last = withFrameMillis { it }
        var minute = last
        var frames = 0
        var touches = live.touch.touches
        var runs = live.drops.runs
        while (true) {
            onScreen.awaitOnScreen()
            live.frost = frostNow
            live.fog = fogNow
            if (live.finger || live.drops.moving) delay(FRAME_MS)
            else withTimeoutOrNull(LiveDrops.SLOW_MS) { snapshotFlow { live.finger }.first { it } }
            val now = withFrameMillis { it }
            val dt = now - last
            last = now
            val marks = live.touch.frame(dt, live.frost, live.fog) || live.marksChanged
            if (marks) {
                live.marksChanged = false
                live.mask = live.touch.marks.takeIf { !it.isUntouched() }?.let(::maskOf)
            }
            live.drops.fog = if (animated) live.fog else 0f
            if (live.drops.step(dt) || marks) { live.tick++; frames++ }
            if (now - minute >= 60_000) {
                if (live.touch.touches > touches || live.drops.runs > runs) {
                    DebugLog.i("Glass", "за минуту: касаний ${live.touch.touches - touches}, скатилось капель ${live.drops.runs - runs}, кадров $frames")
                }
                minute = now; frames = 0; touches = live.touch.touches; runs = live.drops.runs
            }
        }
    }
}

/** The finger's marks cut out of the glass, the tracks and the drops; drawn over the pictures of the glass, in its layer. */
internal fun DrawScope.drawLiveGlass(live: LiveGlass) {
    val ice = Color(ICE)
    for (t in live.drops.trails) {
        if (t.points.size < 4) continue
        val path = Path()
        path.moveTo(t.points[0] * density, t.points[1] * density)
        for (i in 2 until t.points.size step 2) path.lineTo(t.points[i] * density, t.points[i + 1] * density)
        fun stroke(widthDp: Float) = Stroke(widthDp * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // wet edges, then the clear way between them
        drawPath(path, ice.copy(alpha = 0.22f * t.clear), style = stroke(t.width * 2 + 1f))
        drawPath(path, Color.Black.copy(alpha = 0.9f * t.clear), style = stroke(t.width * 2), blendMode = BlendMode.DstOut)
    }
    live.mask?.let { m ->
        val w = live.touch.marks
        val size = IntSize((w.cols * w.cell * density).toInt(), (w.rows * w.cell * density).toInt())
        drawImage(m, dstSize = size, filterQuality = FilterQuality.Medium, blendMode = BlendMode.DstOut)
    }
    for (d in live.drops.drops) {
        val c = Offset(d.x * density, d.y * density)
        val r = d.r * density
        // the mist is gone where the water is
        drawCircle(Color.Black.copy(alpha = 0.6f), r, c, blendMode = BlendMode.DstOut)
        drawCircle(ice.copy(alpha = 0.12f), r, c)
        drawCircle(ice.copy(alpha = 0.45f), r, c, style = Stroke((r * 0.18f).coerceAtLeast(1f)))
        drawCircle(ice.copy(alpha = 0.9f), r * 0.26f, Offset(c.x - r * 0.38f, c.y - r * 0.38f))
    }
}

/** Lets [live] see the finger without taking it: the app under the glass gets the same touches. */
internal fun Modifier.seesTouches(live: LiveGlass): Modifier = this then SeesTouches(live)

private data class SeesTouches(val live: LiveGlass) : ModifierNodeElement<SeesTouchesNode>() {
    override fun create() = SeesTouchesNode(live)
    override fun update(node: SeesTouchesNode) { node.live = live }
    override fun InspectorInfo.inspectableProperties() { name = "seesTouches" }
}

private class SeesTouchesNode(var live: LiveGlass) : Modifier.Node(), PointerInputModifierNode {
    private var id: PointerId? = null

    /** without this the layer on top would keep the touches from everything under it */
    override fun sharePointerInputWithSiblings() = true

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Initial) return
        val density = requireDensity().density
        for (c in pointerEvent.changes) {
            val x = c.position.x / density
            val y = c.position.y / density
            when {
                id == null && c.pressed && !c.previousPressed -> {
                    id = c.id
                    if (live.touch.down(x, y, live.fog)) live.marksChanged = true
                    live.finger = true
                }
                c.id != id -> Unit
                c.pressed -> if (live.touch.move(x, y, live.fog)) live.marksChanged = true
                else -> lifted()
            }
        }
    }

    override fun onCancelPointerInput() = lifted()
    override fun onDetach() = lifted()

    private fun lifted() {
        if (id == null) return
        id = null
        live.touch.up()
        live.finger = false
    }
}

/** with the wait for the next frame of the screen: about 30 a second */
private const val FRAME_MS = 26L
