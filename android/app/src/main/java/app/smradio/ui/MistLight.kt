package app.smradio.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import app.smradio.debug.DebugLog
import app.smradio.weather.BreathFog
import app.smradio.weather.Mist
import java.nio.ByteBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/** What lies behind the weather glass: while there is mist on it, the glass looks at it to know the light. */
class BehindGlass {
    /** the glass is misted; otherwise the screen is drawn as if there were no glass */
    internal var watched by mutableStateOf(false)
    internal var layer: GraphicsLayer? = null
    /** takes the picture of a layer; a test without a graphics processor puts its own here */
    internal var shoot: suspend (GraphicsLayer) -> Bitmap = { it.toImageBitmap().asAndroidBitmap() }
}

/** Marks what lies behind the glass. */
fun Modifier.behindGlass(b: BehindGlass): Modifier = composed {
    val layer = rememberGraphicsLayer()
    drawWithContent {
        if (b.watched) {
            layer.record { this@drawWithContent.drawContent() }
            b.layer = layer
            drawLayer(layer)
        } else {
            b.layer = null
            drawContent()
        }
    }
}

/**
 * The light that the mist scatters: a tiny copy of the screen, blurred by [Mist.light]. Renewed once in [LIGHT_MS],
 * sooner after a touch (it may have opened another screen), never with every frame; null while there is no mist.
 */
@Composable
internal fun mistLight(behind: BehindGlass?, misty: Boolean, size: IntSize, live: LiveGlass?): ImageBitmap? {
    var light by remember(size) { mutableStateOf<ImageBitmap?>(null) }
    val small = rememberGraphicsLayer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val onScreen = LocalOnScreen.current
    // the glass was switched off in the mist: nobody looks at the screen any more
    DisposableEffect(behind) { onDispose { behind?.watched = false } }
    LaunchedEffect(behind, misty, size, live, density) {
        behind?.watched = misty
        if (!misty || size.width < 2 || size.height < 2) { light = null; return@LaunchedEffect }
        val cell = CELL_DP * density.density
        val cols = ceil(size.width / cell).toInt()
        val rows = ceil(size.height / cell).toInt()
        var last: IntArray? = null
        // after a failure the next try waits; the log hears of it once
        var failedAt: Long? = null
        var told = false
        while (true) {
            onScreen.awaitOnScreen()
            val shot = behind?.layer?.takeIf { failedAt.let { at -> at == null || withFrameMillis { t -> t } - at >= RETRY_MS } }?.let { big ->
                try {
                    failedAt = null
                    small.record(density, direction, IntSize(cols, rows)) { scale(1 / cell, Offset.Zero) { drawLayer(big) } }
                    behind.shoot(small)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // the mist stays, with the light it had or lit by the room only
                    failedAt = withFrameMillis { it }
                    if (!told) DebugLog.w("Glass", "снимок света не удался: $e")
                    told = true
                    null
                }
            }
            if (shot != null || last == null) withContext(Dispatchers.Default) {
                mistGrain   // made once, not on the main thread
                val px = IntArray(cols * rows)
                shot?.copy(Bitmap.Config.ARGB_8888, false)?.getPixels(px, 0, cols, 0, 0, cols, rows)
                if (last?.contentEquals(px) == true) null
                else { last = px; Bitmap.createBitmap(Mist.light(px, cols, rows, CELL_DP), cols, rows, Bitmap.Config.ARGB_8888).asImageBitmap() }
            }?.let { light = it }
            delay(AFTER_TOUCH_MS)
            // the screen may still be changing for a moment after the touch
            if (live != null && !live.finger && live.sinceTouch() > SETTLE_MS) {
                withTimeoutOrNull(LIGHT_MS - AFTER_TOUCH_MS) { snapshotFlow { live.finger }.drop(1).first() }
            }
        }
    }
    return light
}

/** The suspension: how much water is in each pixel, over the whole screen. Only its alpha counts. */
private val mistGrain: ShaderBrush by lazy {
    val tile = Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ALPHA_8)
    tile.copyPixelsFromBuffer(ByteBuffer.wrap(Mist.grain(TILE, seed = 7)))
    ShaderBrush(BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT))
}

/** The mist: the light where the water is. Its layer is added to the screen ([MistBlend]), not laid over it. */
internal fun DrawScope.drawMist(light: ImageBitmap) {
    val cell = CELL_DP * density
    drawImage(light, dstSize = IntSize((light.width * cell).toInt(), (light.height * cell).toInt()), filterQuality = FilterQuality.Low)
    drawRect(mistGrain, blendMode = BlendMode.DstIn)
}

/** Adds the light, the less the brighter the screen is there: amber stays amber, black on a bright tab stays black. */
internal val MistBlend = BlendMode.Screen

/** Leaves of a layer of mist only what a breath has fogged: uneven soft blobs at the bottom edge. */
internal fun DrawScope.drawBreath(breath: BreathFog, color: Color) {
    val r0 = breath.radius * size.width
    for (k in 0 until 7) {
        val c = Offset(size.width / 2 + cos(k * 2.3f) * r0 * 0.35f, size.height + sin(k * 1.7f) * r0 * 0.12f - r0 * 0.15f)
        val r = (r0 * (0.7f + 0.3f * ((k * 37) % 10) / 10f)).coerceAtLeast(1f)
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = color.alpha * breath.level), Color.Transparent), c, r), r, c)
    }
}

/** one pixel of the small copy of the screen */
private const val CELL_DP = 4f
private const val TILE = 512
private const val LIGHT_MS = 1_000L
private const val AFTER_TOUCH_MS = 250L
private const val RETRY_MS = 30_000L
private const val SETTLE_MS = 1_200L
