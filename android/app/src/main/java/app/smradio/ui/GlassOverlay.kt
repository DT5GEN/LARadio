package app.smradio.ui

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.weather.FrostStyle
import app.smradio.weather.Glass
import app.smradio.weather.GlassWipe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** A bit of scraped-off ice falling down the glass (dp, dp per second). */
private class Crumb(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float, val size: Float)

/** The wiped places as a soft mask: one pixel per cell, scaled up smoothly. */
private fun maskOf(w: GlassWipe): ImageBitmap {
    val px = IntArray(w.cols * w.rows) { ((w.clear[it] * 255).toInt().coerceIn(0, 255) shl 24) }
    return android.graphics.Bitmap.createBitmap(px, w.cols, w.rows, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

/**
 * The weather glass over the whole app: frost growing from the edges and fog. Drawn once per change (not every
 * frame: the equalizer under it moves all the time), at half the screen resolution and scaled up smoothly. Grows
 * and melts slowly (5 s, redrawn in 5 % steps).
 *
 * [wiping] (a tap on the weather corner): touches go to the glass — a swipe scrapes the ice off (bits of it fall in a
 * hard frost), a finger held still thaws a spot; the ice grows back over a few minutes ([GlassWipe]). The mode ends
 * with "done" or after [WIPE_IDLE_MS] without a touch. Otherwise the glass takes no touches.
 */
@Composable
fun GlassOverlay(glass: Glass, style: FrostStyle, wiping: Boolean = false, onWipeDone: () -> Unit = {}) {
    val frost by animateFloatAsState(glass.frost, tween(5000), label = "frost")
    val fog by animateFloatAsState(glass.fog, tween(5000), label = "fog")
    if (frost < 0.01f && fog < 0.01f) return
    var size by remember { mutableStateOf(IntSize.Zero) }
    val qFrost = (frost * 20).roundToInt() / 20f
    val qFog = (fog * 20).roundToInt() / 20f
    val density = LocalDensity.current.density
    var picture by remember { mutableStateOf<GlassPicture?>(null) }
    LaunchedEffect(size, qFrost, qFog, style, density) {
        if (size.width < 2 || size.height < 2) return@LaunchedEffect
        picture = withContext(Dispatchers.Default) {
            renderGlass(size.width / 2, size.height / 2, qFrost, qFog, style, density / 2)
        }
    }

    // what has been wiped off; kept while the glass stays the same size
    val wipe = remember(size, density) { if (size.width < 2) null else GlassWipe(size.width / density, size.height / density) }
    var wipeTick by remember { mutableIntStateOf(0) }
    val mask = remember(wipe, wipeTick) { wipe?.takeIf { !it.isUntouched() }?.let(::maskOf) }
    val crumbs = remember { ArrayList<Crumb>() }
    var crumbTick by remember { mutableIntStateOf(0) }
    var holdAt by remember { mutableStateOf<Offset?>(null) }   // dp, while a finger is down
    var movedAt by remember { mutableLongStateOf(0L) }
    var touchedAt by remember { mutableLongStateOf(0L) }
    val frostNow by rememberUpdatedState(frost)
    val done by rememberUpdatedState(onWipeDone)

    // the ice grows back
    LaunchedEffect(wipe) {
        val w = wipe ?: return@LaunchedEffect
        while (true) {
            delay(1000)
            if (holdAt == null && w.regrow(1000)) wipeTick++
        }
    }
    // while wiping: a still finger thaws its spot, scraped bits fall
    LaunchedEffect(wiping, wipe) {
        val w = wipe ?: return@LaunchedEffect
        if (!wiping) { crumbs.clear(); return@LaunchedEffect }
        var last = withFrameMillis { it }
        while (true) {
            val now = withFrameMillis { it }
            val dt = (now - last).coerceIn(0, 100)
            last = now
            val at = holdAt
            if (at != null && SystemClock.uptimeMillis() - movedAt > STILL_MS && w.thaw(at.x, at.y, dt, frostNow)) wipeTick++
            if (crumbs.isNotEmpty()) {
                val s = dt / 1000f
                crumbs.forEach { it.vy += 900f * s; it.x += it.vx * s; it.y += it.vy * s; it.life -= s * 1.3f }
                crumbs.removeAll { it.life <= 0f || it.y > w.h }
                crumbTick++
            }
        }
    }
    LaunchedEffect(wiping, touchedAt) {
        if (!wiping) return@LaunchedEffect
        delay(WIPE_IDLE_MS)
        done()
    }

    val touch = if (wiping && wipe != null) Modifier.pointerInput(wipe) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            touchedAt = SystemClock.uptimeMillis()
            movedAt = touchedAt
            var anchor = down.position
            holdAt = anchor / density
            val slop = 6.dp.toPx()
            while (true) {
                val ev = awaitPointerEvent()
                val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed) break
                c.consume()
                val p = c.position
                if ((p - anchor).getDistance() > slop) {
                    val a = anchor / density
                    val b = p / density
                    if (wipe.scrape(a.x, a.y, b.x, b.y)) {
                        wipeTick++
                        if (frostNow > 0.4f && crumbs.size < 60) repeat(2) {
                            crumbs += Crumb(b.x, b.y, (Math.random().toFloat() - 0.5f) * 120f, Math.random().toFloat() * 60f - 40f, 1f, 1.2f + Math.random().toFloat() * 1.8f)
                        }
                    }
                    anchor = p
                    holdAt = b
                    movedAt = SystemClock.uptimeMillis()
                    touchedAt = movedAt
                }
            }
            holdAt = null
            touchedAt = SystemClock.uptimeMillis()
        }
    } else Modifier

    Box(Modifier.fillMaxSize()) {
        Canvas(
            Modifier.fillMaxSize()
                .onSizeChanged { size = it }
                // its own layer, so the wiped places can be cut out of the glass
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .then(touch),
        ) {
            val p = picture ?: return@Canvas
            val dst = IntSize(this.size.width.toInt(), this.size.height.toInt())
            val smooth = FilterQuality.Medium
            drawImage(p.haze, dstSize = dst, filterQuality = smooth)
            drawImage(p.glow, dstSize = dst, filterQuality = smooth, alpha = 0.55f, colorFilter = ColorFilter.tint(Lit, BlendMode.SrcIn))
            drawImage(p.lines, dstSize = dst, filterQuality = smooth)
            val w = wipe
            if (mask != null && w != null) {
                val md = IntSize((w.cols * w.cell * density).toInt(), (w.rows * w.cell * density).toInt())
                drawImage(mask, dstSize = md, filterQuality = smooth, blendMode = BlendMode.DstOut)
            }
            if (crumbTick < 0) return@Canvas   // reads the tick: falling bits redraw the glass
            for (c in crumbs) {
                val s = c.size * density
                drawRect(Color(ICE).copy(alpha = (c.life * 0.9f).coerceIn(0f, 1f)), Offset(c.x * density, c.y * density), Size(s, s))
            }
        }
        if (wiping) {
            Column(
                Modifier.align(Alignment.TopCenter).padding(top = 44.dp, start = 16.dp, end = 16.dp).widthIn(max = 420.dp)
                    .background(Color(0xCC07120B), RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(R.string.weather_wipe_hint), color = TextMain, fontSize = 12.sp, lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                )
                Box(Modifier.padding(top = 6.dp)) {
                    FilterChip(stringResource(R.string.weather_wipe_done), true, Lit) { done() }
                }
            }
        }
    }
}

private const val STILL_MS = 150L
private const val WIPE_IDLE_MS = 20_000L
