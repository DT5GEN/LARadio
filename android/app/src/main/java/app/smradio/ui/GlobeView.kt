package app.smradio.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

/** The outlines of the countries: read once while the app runs, not on the main thread. */
private object GlobeLines {
    @Volatile private var read: GlobeMath.Lines? = null

    suspend fun get(context: Context): GlobeMath.Lines = read ?: withContext(Dispatchers.IO) {
        GlobeMath.read(context.assets.open("globe/lines.txt").bufferedReader().use { it.readText() }).also { read = it }
    }
}

/** The system has the animations switched off. */
internal suspend fun still(): Boolean = currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f

private fun Density.radius(size: Size): Float = (size.minDimension / 2 - 10.dp.toPx()).coerceAtLeast(1f)

/**
 * The globe: the outlines and the dots of [places] in the colours of the theme, [chosen] with a ring round it. Three
 * layers: the ball itself is drawn once, the lines only while it turns, the ring alone goes on at rest. [onHold]: a
 * finger took it, [onTurn]: turned it, [onLeave]: let it go.
 * The first two keep their picture (Offscreen): without that the phone draws all the lines again for every frame of the ring.
 */
@Composable
internal fun GlobeView(turn: GlobeTurn, places: List<Place>, chosen: Place?, onHold: () -> Unit, onTurn: () -> Unit, onLeave: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lines by produceState<GlobeMath.Lines?>(null) { value = GlobeLines.get(context) }
    val hold by rememberUpdatedState(onHold)
    val turned by rememberUpdatedState(onTurn)
    val leave by rememberUpdatedState(onLeave)
    LaunchedEffect(turn) {
        snapshotFlow { turn.moving }.collectLatest { moving ->
            if (!moving) return@collectLatest
            if (still()) return@collectLatest turn.jump()
            var last = withFrameNanos { it }
            // folded away or with the screen off there are no frames, and it waits here
            while (turn.moving) withFrameNanos { t -> turn.step(((t - last) / 1e9f).coerceIn(0f, 0.05f)); last = t }
        }
    }
    Box(
        modifier.pointerInput(turn) {
            detectDragGestures(onDragStart = { hold() }, onDragEnd = { leave() }, onDragCancel = { leave() }) { change, by ->
                change.consume()
                turn.drag(by.x, by.y, radius(Size(size.width.toFloat(), size.height.toFloat())))
                turned()
            }
        },
    ) {
        Spacer(Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).ball())
        Spacer(Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).outlines(turn, lines, places))
        Ring(turn, chosen)
    }
}

/** The dark ball, lighter where the light falls, with a glowing edge. */
private fun Modifier.ball(): Modifier = drawWithCache {
    val r = radius(size)
    val c = Offset(size.width / 2, size.height / 2)
    val glow = 8.dp.toPx()
    val dark = lerp(Bg, Color.Black, 0.5f)
    val body = Brush.radialGradient(0f to lerp(Bg, Lit, 0.13f), 0.75f to lerp(Bg, Lit, 0.04f), 1f to dark, center = c - Offset(r * 0.3f, r * 0.35f), radius = r * 1.3f)
    val edge = Brush.radialGradient((r - glow / 2) / (r + glow) to Color.Transparent, r / (r + glow) to Lit.copy(alpha = 0.4f), 1f to Color.Transparent, center = c, radius = r + glow)
    val line = Stroke(1.4.dp.toPx())
    onDrawBehind {
        drawCircle(body, r, c)
        drawCircle(edge, r + glow, c)
        drawCircle(Lit, r, c, style = line)
    }
}

/** Many lines in one drawing. Android below 10 cannot do that on the screen: there they are drawn one by one. */
private class Ribbons(lines: Int) {
    private val corners = FloatArray(lines * 16)
    private val stripes = GlobeMath.stripes(lines)
    private val colors = IntArray(lines * 8)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var painted = 0

    fun draw(canvas: Canvas, lines: FloatArray, n: Int, width: Float, color: Int) {
        if (n == 0) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            paint.strokeWidth = width
            paint.color = color
            return canvas.drawLines(lines, 0, n, paint)
        }
        if (color != painted) {
            painted = color
            for (i in colors.indices) colors[i] = if (i % 4 == 0 || i % 4 == 3) color and 0xFFFFFF else color
        }
        paint.color = android.graphics.Color.WHITE
        // the edge fades over one point of the screen
        val size = GlobeMath.ribbons(lines, n, (width / 2 - 0.5f).coerceAtLeast(0.1f), 1f, corners)
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, size, corners, 0, null, 0, colors, 0, stripes, 0, n / 4 * GlobeMath.STRIPES, paint)
    }
}

private fun Modifier.outlines(turn: GlobeTurn, lines: GlobeMath.Lines?, places: List<Place>): Modifier = drawWithCache {
    val grid = GRID
    val out = FloatArray(maxOf(lines?.room ?: 0, grid.room, places.size * 2))
    val dots = Paint(Paint.ANTI_ALIAS_FLAG)
    val net = Ribbons(grid.room / 4)
    val glow = Ribbons((lines?.room ?: 0) / 4)
    val sharp = Ribbons((lines?.room ?: 0) / 4)
    val r = radius(size)
    fun DrawScope.stroke(by: Ribbons, n: Int, width: Float, color: Color) = drawIntoCanvas { by.draw(it.nativeCanvas, out, n, width, color.toArgb()) }
    onDrawBehind {
        val lon = turn.lon
        val lat = turn.lat
        drawContext.transform.translate(size.width / 2, size.height / 2)
        stroke(net, GlobeMath.project(grid, lon, lat, r, out), 0.7.dp.toPx(), Lit.copy(alpha = 0.13f))
        if (lines != null) {
            val n = GlobeMath.project(lines, lon, lat, r, out)
            stroke(glow, n, 3.4.dp.toPx(), Lit.copy(alpha = 0.16f))
            stroke(sharp, n, 1.dp.toPx(), Lit.copy(alpha = 0.78f))
        }
        var n = 0
        for (i in places.indices) {
            val p = GlobeMath.point(places[i], lon, lat)
            if (p.depth > 0.05f) { out[n++] = p.x * r; out[n++] = p.y * r }
        }
        dots.strokeWidth = 2.dp.toPx()
        dots.color = Sand.copy(alpha = 0.45f).toArgb()
        drawIntoCanvas { it.nativeCanvas.drawPoints(out, 0, n, dots) }
        drawContext.transform.translate(-size.width / 2, -size.height / 2)
    }
}

private val GRID by lazy { GlobeMath.grid() }

/** The dot of the chosen country and the ring that spreads from it. */
@Composable
private fun Ring(turn: GlobeTurn, chosen: Place?) {
    // below zero: no ring, the animations are off
    val spread = remember { mutableFloatStateOf(-1f) }
    val onScreen = LocalOnScreen.current
    LaunchedEffect(Unit) {
        while (!still()) {
            onScreen.awaitOnScreen()
            withInfiniteAnimationFrameMillis { spread.floatValue = (it % RING_MS) / RING_MS.toFloat() }
        }
    }
    Spacer(
        Modifier.fillMaxSize().graphicsLayer {}.drawBehind {
            val p = chosen?.let { GlobeMath.point(it, turn.lon, turn.lat) } ?: return@drawBehind
            if (p.depth <= 0f) return@drawBehind
            val r = radius(size)
            val at = Offset(size.width / 2 + p.x * r, size.height / 2 + p.y * r)
            val s = spread.floatValue
            if (s >= 0f) drawCircle(Sand.copy(alpha = 0.8f * (1 - s)), (5 + 20 * s).dp.toPx(), at, style = Stroke(2.dp.toPx()))
            drawCircle(Brush.radialGradient(listOf(Sand.copy(alpha = 0.55f), Color.Transparent), at, 13.dp.toPx()), 13.dp.toPx(), at)
            drawCircle(Sand, 5.dp.toPx(), at)
        },
    )
}

private const val RING_MS = 1500L
