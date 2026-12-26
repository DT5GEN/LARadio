package app.smradio.ui

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import app.smradio.weather.Fall
import app.smradio.weather.FrostStyle
import app.smradio.weather.Glass
import app.smradio.weather.LightFall
import app.smradio.weather.LightGlass
import app.smradio.weather.Mist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * The light weather glass over the app ([LightGlass]): a still picture along the edges and the few that fall
 * ([LightFall]). It does not look at the screen under it, takes no touches and asks for frames only while something falls.
 */
@Composable
internal fun LightGlassOverlay(glass: Glass, style: FrostStyle) {
    val density = LocalDensity.current.density
    var size by remember { mutableStateOf(IntSize.Zero) }
    var picture by remember { mutableStateOf<ImageBitmap?>(null) }
    val shown = remember { Animatable(0f) }
    val frost = (glass.frost * 20).roundToInt() / 20f
    val fog = (Mist.strength(glass.fog) * 20).roundToInt() / 20f
    LaunchedEffect(size, frost, fog, style, density) {
        if (size.width < 2 || size.height < 2) return@LaunchedEffect
        picture = if (frost == 0f && fog == 0f) null
        else withContext(Dispatchers.Default) { edgePicture(size.width / 2, size.height / 2, frost, fog, style, density / 2) }
        if (picture != null) shown.animateTo(1f, tween(3000)) else shown.snapTo(0f)
    }
    Box(Modifier.fillMaxSize().onSizeChanged { size = it }) {
        picture?.let { p ->
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value; compositingStrategy = CompositingStrategy.ModulateAlpha }) {
                drawImage(p, dstSize = IntSize(this.size.width.toInt(), this.size.height.toInt()), filterQuality = FilterQuality.Medium)
            }
        }
        LightFalling(glass.fall, size)
    }
}

/** The strip of frost and mist, [w]×[h] pixels, [scale] of them in a dp; as weak as it is to be seen. */
private fun edgePicture(w: Int, h: Int, frost: Float, fog: Float, style: FrostStyle, scale: Float): ImageBitmap {
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    val whole = android.graphics.Rect(0, 0, w, h)
    val smooth = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    if (frost > 0f) {
        val ice = renderGlass(w, h, frost, style, scale)
        canvas.drawBitmap(ice.haze.asAndroidBitmap(), null, whole, smooth)
        canvas.drawBitmap(ice.lines.asAndroidBitmap(), null, whole, smooth)
    }
    if (fog > 0f) canvas.drawColor((ICE and 0xFFFFFF) or ((fog * 255).toInt() shl 24))
    // how much of it is left where: a coarse picture, scaled up smoothly
    val cell = 4
    val cols = w / cell + 1
    val rows = h / cell + 1
    val left = IntArray(cols * rows) {
        val a = LightGlass.edge((it % cols + 0.5f) * w / cols / scale, (it / cols + 0.5f) * h / rows / scale, w / scale, h / scale)
        (a * LightGlass.STRENGTH * 255).roundToInt() shl 24
    }
    smooth.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    canvas.drawBitmap(Bitmap.createBitmap(left, cols, rows, Bitmap.Config.ARGB_8888), null, whole, smooth)
    return out.asImageBitmap()
}

/** With the system's animations off nothing falls. */
@Composable
private fun LightFalling(fall: Fall, size: IntSize) {
    val density = LocalDensity.current.density
    val animated = remember { ValueAnimator.areAnimatorsEnabled() }
    val now by rememberUpdatedState(fall)
    val falls = animated && size.width >= 2 && size.height >= 2
    val live = remember(size, density) { LightFall(size.width / density, size.height / density) }
    val ice = remember(density) { IcePictures(density) }
    var tick by remember { mutableIntStateOf(0) }
    val onScreen = LocalOnScreen.current
    LaunchedEffect(live, falls, fall != Fall.NONE) {
        if (!falls || now == Fall.NONE && live.bits.isEmpty()) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (now != Fall.NONE || live.bits.isNotEmpty()) {
            if (!onScreen.value) { onScreen.awaitOnScreen(); last = withFrameMillis { it } }
            delay(if (live.bits.isEmpty()) 200L else FRAME_MS)
            val t = withFrameMillis { it }
            live.step(t - last, now)
            last = t
            tick++
        }
    }
    LaunchedEffect(ice, falls, fall.snow > 0) { if (falls && now.snow > 0) withContext(Dispatchers.Default) { ice.prepare() } }
    Canvas(Modifier.fillMaxSize().graphicsLayer()) {
        if (tick < 0) return@Canvas
        for (b in live.bits) {
            val at = Offset(b.x * density, b.y * density)
            if (b.snow) withTransform({ translate(at.x, at.y); rotate(b.angle, Offset.Zero) }) { drawIce(ice, b.pattern, 0f, b.r * density * IcePictures.ROOM * 2, SNOW) }
            else drawLine(Color(ICE).copy(alpha = RAIN), at - Offset(0f, b.r * density), at + Offset(0f, b.r * density), 1.2f * density, StrokeCap.Round)
        }
    }
}

private const val SNOW = 0.5f
private const val RAIN = 0.3f

/** with the wait for the next frame of the screen: about 30 a second */
private const val FRAME_MS = 26L
