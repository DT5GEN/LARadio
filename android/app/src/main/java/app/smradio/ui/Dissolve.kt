package app.smradio.ui

import android.animation.ValueAnimator
import android.graphics.Bitmap
import app.smradio.debug.DebugLog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The dust of controls that have just hidden, drawn by [DustOverlay] over the page. */
@Stable
internal class DustField {
    val clouds = mutableStateListOf<DustCloud>()
    var origin by mutableStateOf(Offset.Zero)
}

/** Draws the dust of [field]: put it last in the box that holds the controls, so it lies on top. */
@Composable
internal fun DustOverlay(field: DustField, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(0L) }
    val busy = field.clouds.isNotEmpty()
    LaunchedEffect(busy) {
        while (field.clouds.isNotEmpty()) {
            withFrameMillis { t ->
                now = t
                field.clouds.forEach { it.start(t) }
            }
            field.clouds.removeAll { !it.alive(now) }
        }
    }
    Canvas(modifier.onGloballyPositioned { field.origin = it.positionInWindow() }) {
        val t = now
        val pixel = DUST_PIXEL.toPx()
        // a faint square around each pixel: the glow of the screen
        val glow = pixel * 3
        for (cloud in field.clouds) {
            cloud.forEach(t) { x, y, alpha, argb ->
                val color = Color(argb)
                drawRect(color.copy(alpha = alpha * 0.22f), Offset(x - pixel, y - pixel), Size(glow, glow))
                drawRect(color.copy(alpha = alpha), Offset(x, y), Size(pixel, pixel))
            }
        }
    }
}

/**
 * [content] while [visible]; when it hides it crumbles into dust that flies [up] or down (with "remove animations" on
 * in the system it simply goes). It comes back with a short fade.
 */
@Composable
internal fun Dissolving(visible: Boolean, field: DustField, up: Boolean, content: @Composable () -> Unit) {
    val layer = rememberGraphicsLayer()
    val shown by rememberUpdatedState(visible)
    var where by remember { mutableStateOf(Offset.Zero) }
    var was by remember { mutableStateOf(visible) }
    val density = LocalDensity.current.density
    LaunchedEffect(visible) {
        val hiding = was && !visible
        was = visible
        if (!hiding || !ValueAnimator.areAnimatorsEnabled() || layer.size == IntSize.Zero) return@LaunchedEffect
        val bitmap = runCatching { layer.toImageBitmap().asAndroidBitmap() }.getOrNull() ?: return@LaunchedEffect
        val at = where - field.origin
        val cloud = withContext(Dispatchers.Default) { runCatching { dustOf(bitmap, at, up, density) }.getOrNull() }
        if (cloud != null) {
            field.clouds += cloud
            DebugLog.i("Lyrics", "кнопки рассыпались: ${if (up) "вверх" else "вниз"}")
        }
    }
    Box(
        Modifier
            .onGloballyPositioned { where = it.positionInWindow() }
            // the last picture of the controls is kept, to crumble once they are gone
            .drawWithContent {
                if (shown) {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                } else {
                    drawContent()
                }
            },
    ) {
        AnimatedVisibility(visible, enter = fadeIn(tween(ENTER_MS)) + expandVertically(tween(ENTER_MS)), exit = ExitTransition.None) {
            content()
        }
    }
}

/** the lit pixels of the picture, on a grid, at most [MAX_DUST] of them */
private fun dustOf(picture: Bitmap, at: Offset, up: Boolean, density: Float): DustCloud? {
    val bitmap = if (picture.config == Bitmap.Config.HARDWARE) picture.copy(Bitmap.Config.ARGB_8888, false) else picture
    val w = bitmap.width
    val h = bitmap.height
    if (w == 0 || h == 0) return null
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    var step = (DUST_STEP * density).roundToInt().coerceAtLeast(2)
    while (true) {
        val xs = ArrayList<Float>()
        val ys = ArrayList<Float>()
        val colors = ArrayList<Int>()
        for (y in 0 until h step step) for (x in 0 until w step step) {
            val argb = pixels[y * w + x]
            val c = Color(argb)
            if (c.alpha < 0.4f || c.luminance() < 0.12f) continue
            xs += at.x + x
            ys += at.y + y
            colors += argb
        }
        if (xs.size <= MAX_DUST) return if (xs.isEmpty()) null else DustCloud(xs.toFloatArray(), ys.toFloatArray(), colors.toIntArray(), up, density)
        step++
    }
}

private const val ENTER_MS = 180
private const val DUST_STEP = 2.5f
private const val MAX_DUST = 1_800
private val DUST_PIXEL = 1.6.dp
