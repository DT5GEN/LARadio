package app.smradio.ui

import android.animation.ValueAnimator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import app.smradio.debug.DebugLog
import app.smradio.weather.Fall
import app.smradio.weather.GlassTouch
import app.smradio.weather.GlassTurn
import app.smradio.weather.GlassWipe
import app.smradio.weather.LiveDrops
import app.smradio.weather.TiltSensor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Random
import kotlin.math.abs

/**
 * Keeps the water on the glass while the phone is turned: the screen is made anew then, the water stays where it was.
 * A window of another size (two windows, a folding phone) gets a new glass.
 */
class GlassKeeper(/** where the drops come and how big: a test wants the same ones every time */ private val random: () -> Random = ::Random) {
    private var live: LiveGlass? = null
    private var ice: GlassWipe? = null
    private var iceTurn: GlassTurn? = null

    internal fun liveOf(turn: GlassTurn): LiveGlass {
        val old = live
        if (old != null && same(old.turn, turn)) return old.also { it.turn = turn }
        return LiveGlass(turn, random()).also { live = it }
    }

    /** the scraped ice, turned with the screen */
    internal fun iceOf(turn: GlassTurn): GlassWipe {
        val old = ice
        val was = iceTurn
        if (old != null && was != null && same(was, turn) && was.rotation == turn.rotation) return old
        val now = if (old != null && was != null && same(was, turn)) old.turned(was, turn) else GlassWipe(turn.screenW, turn.screenH)
        ice = now; iceTurn = turn
        return now
    }

    private fun same(a: GlassTurn, b: GlassTurn) = abs(a.w - b.w) < 1f && abs(a.h - b.h) < 1f
}

/** What lives on the weather glass while the app is used: marks of the finger ([GlassTouch]) and drops ([LiveDrops]). */
internal class LiveGlass(turn: GlassTurn, random: Random = Random()) {
    /** how the screen is turned over the glass now; the water knows nothing of it */
    var turn by mutableStateOf(turn)
    val touch = GlassTouch(turn.w, turn.h)
    val drops = LiveDrops(turn.w, turn.h, random)

    /** wakes the loop of frames before its slow step: a finger, a phone tilted so that something runs */
    val wake = Channel<Unit>(Channel.CONFLATED)

    /** the sensor says where the phone is tilted; without one the water runs down the screen */
    var sensed = false
        private set

    fun tilted(x: Float, y: Float) {
        sensed = true
        drops.pull(x, y)
        if (!drops.moving && drops.restless) wake.trySend(Unit)
    }

    fun downTheScreen() { sensed = false; drops.pull(turn.downX, turn.downY) }

    /** from pixels of the glass to those of the screen */
    fun matrix(density: Float): Matrix {
        val t = turn
        val x0 = t.screenX(0f, 0f); val y0 = t.screenY(0f, 0f)
        return Matrix().apply {
            this[0, 0] = t.screenX(1f, 0f) - x0; this[0, 1] = t.screenY(1f, 0f) - y0
            this[1, 0] = t.screenX(0f, 1f) - x0; this[1, 1] = t.screenY(0f, 1f) - y0
            this[3, 0] = x0 * density; this[3, 1] = y0 * density
        }
    }

    /**
     * Read while drawing, each by its own layer: the running drops change with every frame, the marks of the finger
     * and all the drops that stand still seldom. Drawing everything every frame cost 2 s of the main thread a minute.
     */
    var runTick by mutableIntStateOf(0)
    var stillTick by mutableIntStateOf(0)
    private val paths = java.util.IdentityHashMap<LiveDrops.Trail, TrailPath>()

    /** the way of a drop in pixels; a running one is only made longer */
    fun pathOf(t: LiveDrops.Trail, density: Float): Path {
        val p = paths.getOrPut(t) { TrailPath() }
        while (p.used + 1 < t.points.size) {
            val x = t.points[p.used] * density
            val y = t.points[p.used + 1] * density
            if (p.used == 0) p.path.moveTo(x, y) else p.path.lineTo(x, y)
            p.used += 2
        }
        return p.path
    }

    fun forgetOldPaths() { if (paths.size > drops.trails.size) paths.keys.retainAll { k -> drops.trails.any { it === k } } }

    private class TrailPath { val path = Path(); var used = 0 }

    var finger = false

    /** there is water on the glass */
    var wet by mutableStateOf(!drops.empty)
    fun lifted() { touch.up(); finger = false }

    /** The finger goes from one place of the screen (dp) to another: takes the drops and the flakes in its way. */
    fun wipeWater(x0: Float, y0: Float, x1: Float, y1: Float) {
        if (drops.empty) return
        val t = turn
        if (!drops.wipe(t.glassX(x0, y0), t.glassY(x0, y0), t.glassX(x1, y1), t.glassY(x1, y1))) return
        runTick++; stillTick++
    }

    private var ice: Pair<Float, IcePictures>? = null
    fun icePictures(density: Float): IcePictures = ice?.takeIf { it.first == density }?.second ?: IcePictures(density).also { ice = density to it }

    var mask: ImageBitmap? = null
    var marksChanged = false
    var frost = 0f
    var fog = 0f
}

/**
 * Runs [live] while the glass is [shown] and the app is on screen: up to 30 frames a second while a finger is on the
 * glass, a drop runs or a flake falls, a few while drops come and flakes melt, otherwise a step a second. With the system's animations off the drops stay still.
 */
@Composable
internal fun LiveGlassFrames(live: LiveGlass, shown: Boolean, frost: Float, fog: State<Float>, fall: Fall = Fall.NONE) {
    val context = LocalContext.current
    val sensor = remember { TiltSensor(context.applicationContext) }
    DisposableEffect(live, shown) { onDispose { sensor.stop() } }
    val frostNow by rememberUpdatedState(frost)
    val fallNow by rememberUpdatedState(fall)
    val onScreen = LocalOnScreen.current
    val animated = remember { ValueAnimator.areAnimatorsEnabled() }
    // at once: the loop below waits for a frame, and in the background there are none
    LaunchedEffect(sensor) { onScreen.collect { if (!it) sensor.stop() } }
    val density = LocalDensity.current.density
    val snows = animated && fall.snow > 0
    LaunchedEffect(live, density, snows) {
        if (snows) live.icePictures(density).let { withContext(Dispatchers.Default) { it.prepare() } }
    }
    LaunchedEffect(live, shown, fog) {
        if (!shown) return@LaunchedEffect
        var last = withFrameMillis { it }
        var minute = last
        var frames = 0
        var stillAt = last
        var touches = live.touch.touches
        var runs = live.drops.runs
        var flakes = live.drops.melted
        // a step may come after the one above has stopped the sensor and before this loop is told to end: the last word is here
        try {
            while (true) {
                if (!onScreen.value) { sensor.stop(); onScreen.awaitOnScreen(); last = withFrameMillis { it } }
                live.drops.fall = if (animated) fallNow else Fall.NONE
                // no water, no sensor
                if (animated && !live.drops.empty && sensor.works) sensor.start(live::tilted)
                else { sensor.stop(); live.downTheScreen() }
                live.frost = frostNow
                live.fog = fog.value
                if (live.finger || live.drops.moving) delay(FRAME_MS)
                else withTimeoutOrNull(if (live.drops.busy) LiveDrops.BUSY_MS else LiveDrops.SLOW_MS) { live.wake.receive() }
                val now = withFrameMillis { it }
                val dt = now - last
                last = now
                val marks = live.touch.frame(dt, live.frost, live.fog) || live.marksChanged
                if (marks) {
                    live.marksChanged = false
                    live.mask = live.touch.marks.takeIf { !it.isUntouched() }?.let(::maskOf)
                }
                live.drops.fog = if (animated) live.fog else 0f
                val ran = live.drops.moving
                val stepped = live.drops.step(dt)
                val runs1 = ran || live.drops.moving
                if (runs1) live.runTick++
                live.wet = !live.drops.empty
                // beads and drops taken on the way may show a moment later than the drop that runs
                if (marks || stepped && (!live.drops.moving || now - stillAt >= STILL_MS)) { live.stillTick++; stillAt = now; live.forgetOldPaths() }
                if (runs1 || marks || stepped) frames++
                if (now - minute >= 60_000) {
                    if (live.touch.touches > touches || live.drops.runs > runs || live.drops.melted > flakes) {
                        DebugLog.i("Glass", "за минуту: касаний ${live.touch.touches - touches}, скатилось капель ${live.drops.runs - runs}, растаяло снежинок ${live.drops.melted - flakes}, капель ${live.drops.drops.size}, кадров $frames")
                    }
                    minute = now; frames = 0; touches = live.touch.touches; runs = live.drops.runs; flakes = live.drops.melted
                }
            }
        } finally { sensor.stop() }
    }
}

/**
 * What stands still on the glass, in its layer: old tracks, the finger's marks, the resting drops. Drawn twice: cut
 * out of the light of the mist, and over the frost.
 */
internal fun DrawScope.drawStillGlass(live: LiveGlass, look: DropLook) {
    val toScreen = live.matrix(density)
    withTransform({ transform(toScreen) }) {
        for (t in live.drops.trails) if (t.done) drawTrail(live, t)
        live.mask?.let { drawWiped(it, live.touch.marks) }
    }
    for (d in live.drops.drops) if (!d.running) drawDrop(live.turn, d, look)
    drawFlakeWater(live, look)
}

/** The drops that run and their tracks: all that is drawn again with every frame. */
internal fun DrawScope.drawRunningDrops(live: LiveGlass, look: DropLook) {
    val toScreen = live.matrix(density)
    withTransform({ transform(toScreen) }) { for (d in live.drops.drops) if (d.running) d.trail?.let { drawTrail(live, it) } }
    for (d in live.drops.drops) if (d.running) drawDrop(live.turn, d, look)
}

/** the way of a drop is clear glass with a soft edge */
private fun DrawScope.drawTrail(live: LiveGlass, t: LiveDrops.Trail) {
    if (t.points.size < 4) return
    val path = live.pathOf(t, density)
    fun cut(widthDp: Float, part: Float) =
        drawPath(path, Color.Black.copy(alpha = part * t.clear), style = Stroke(widthDp * density, cap = StrokeCap.Round, join = StrokeJoin.Round), blendMode = BlendMode.DstOut)
    cut(t.width * 2 + 1.6f, 0.4f)
    cut(t.width * 2, 0.88f)
}

/** How a drop is drawn where no shader bends the screen in it. */
internal enum class DropLook {
    /** a hole in the light of the mist: the lens over it has that light in it */
    CLEAR,
    /** no lens: only a little less of the mist, or the drop would be a black hole in it */
    MISTY,
    /** less ice and shade over the lens of [waterLayer]: with none of it the drop would be darker than what is around */
    THIN,
    /** no lens: clear water with a faint shadow, a bright crescent along its lower side and a small glint */
    WATER,
}

/** The look of a drop in the light of the mist. */
internal fun mistLook(lens: Boolean) = if (lens) DropLook.CLEAR else DropLook.MISTY

internal fun DrawScope.drawDrop(turn: GlassTurn, d: LiveDrops.Drop, look: DropLook) = dropOnScreen(turn, d) { x, y, wayX, wayY, tall ->
    val px = density
    // longer the way it runs; the light stays above at the left
    val upright = abs(wayY)
    withTransform({
        translate(x * px, y * px)
        scale(d.r * px * (1 + (tall - 1) * (1 - upright)), d.r * px * (1 + (tall - 1) * upright), Offset.Zero)
    }) { drawWater(look) }
}

private fun DrawScope.drawWater(look: DropLook) {
    if (look == DropLook.WATER) drawCircle(DropShadow, 1.4f, Offset(0.16f, 0.24f))
    // over black a drop without any mist in it would be a black hole
    drawCircle(when (look) { DropLook.CLEAR -> DropClear; DropLook.MISTY -> DropMisty; else -> DropThin }, 1.1f, Offset.Zero, blendMode = BlendMode.DstOut)
    if (look != DropLook.WATER) return
    drawCircle(DropGleam, 1f, Offset.Zero)
    drawCircle(DropLight, 0.3f, Offset(-0.36f, -0.42f))
}

// the drop's brushes, for a drop of radius 1
private val DropShadow = Brush.radialGradient(0.4f to Color.Transparent, 0.66f to Color.Black.copy(alpha = 0.14f), 1f to Color.Transparent, center = Offset(0.16f, 0.24f), radius = 1.4f)
private val DropClear = Brush.radialGradient(0.86f to Color.Black, 1f to Color.Transparent, center = Offset.Zero, radius = 1.1f)
private val DropThin = Brush.radialGradient(0.86f to Color.Black.copy(alpha = 0.4f), 1f to Color.Transparent, center = Offset.Zero, radius = 1.1f)
private val DropMisty = Brush.radialGradient(0.86f to Color.Black.copy(alpha = 0.25f), 1f to Color.Transparent, center = Offset.Zero, radius = 1.1f)
private val DropGleam = Brush.radialGradient(0.74f to Color.Transparent, 0.94f to Color(ICE).copy(alpha = 0.5f), 1f to Color.Transparent, center = Offset(-0.24f, -0.36f), radius = 1.42f)
private val DropLight = Brush.radialGradient(0f to Color(ICE).copy(alpha = 0.7f), 1f to Color.Transparent, center = Offset(-0.36f, -0.42f), radius = 0.3f)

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
            val sx = c.position.x / density
            val sy = c.position.y / density
            val x = live.turn.glassX(sx, sy)
            val y = live.turn.glassY(sx, sy)
            when {
                id == null && c.pressed && !c.previousPressed -> {
                    id = c.id
                    if (live.touch.down(x, y, live.fog)) live.marksChanged = true
                    live.wipeWater(sx, sy, sx, sy)
                    live.finger = true
                    live.wake.trySend(Unit)
                }
                c.id != id -> Unit
                c.pressed -> {
                    if (live.touch.move(x, y, live.fog)) live.marksChanged = true
                    live.wipeWater(c.previousPosition.x / density, c.previousPosition.y / density, sx, sy)
                }
                else -> lifted()
            }
        }
    }

    override fun onCancelPointerInput() = lifted()
    override fun onDetach() = lifted()

    private fun lifted() {
        if (id == null) return
        id = null
        live.lifted()
    }
}

/** with the wait for the next frame of the screen: about 30 a second */
private const val FRAME_MS = 26L

/** while a drop runs, the resting ones are drawn again this often */
private const val STILL_MS = 300L
