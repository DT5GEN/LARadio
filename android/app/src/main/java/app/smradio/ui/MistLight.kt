package app.smradio.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode as AndroidBlendMode
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.CompositingStrategy as LayerCompositing
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import app.smradio.weather.BreathFog
import app.smradio.weather.Mist
import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** How this Android can light the mist. */
enum class MistOptics {
    /** 13 and newer: the light of the screen, too bright places weakened with their colour kept */
    SHADER,
    /** 12: the light of the screen, a little weaker everywhere */
    MATRIX,
    /** older: no blur on the graphics processor, only the light of the room */
    ROOM;

    companion object {
        fun of(sdk: Int) = when {
            sdk >= Build.VERSION_CODES.TIRAMISU -> SHADER
            sdk >= Build.VERSION_CODES.S -> MATRIX
            else -> ROOM
        }
    }
}

/** What lies behind the weather glass: while there is mist or water on it, the glass looks at it. */
class BehindGlass(internal val optics: MistOptics = MistOptics.of(Build.VERSION.SDK_INT)) {
    /** the glass is misted or wet; otherwise the screen is drawn as if there were no glass */
    internal val watched get() = watchers > 0
    private var watchers by mutableIntStateOf(0)
    internal fun watch() { watchers++ }
    internal fun unwatch() { watchers-- }
    internal var layer: GraphicsLayer? = null
}

/** Marks what lies behind the glass. */
fun Modifier.behindGlass(b: BehindGlass): Modifier = composed {
    val layer = rememberGraphicsLayer()
    drawWithContent {
        if (b.watched) {
            // kept as a picture: the glass draws it once more, and all the texts and buttons need not be drawn twice
            layer.compositingStrategy = CompositingStrategy.Offscreen
            layer.record { this@drawWithContent.drawContent() }
            b.layer = layer
            drawLayer(layer)
        } else {
            b.layer = null
            drawContent()
        }
    }
}

/** The light that the mist scatters: a small blurred copy of the screen on the graphics processor; no copy: the room. */
internal class MistLight(val copy: GraphicsLayer?, val cell: Float)

/**
 * The light of what lies [behind] the glass, while it is [misty]; null without mist. The small copies draw the layer of
 * the screen once more, so they are of the same frame as the screen itself. But the system redraws a layer only when
 * something is new in it, and what moves in the screen is told to the first one that draws it, not to the copies.
 * That is why they are recorded again before each frame the app draws. They ask for no frame of their own.
 */
@Composable
internal fun mistLight(behind: BehindGlass?, misty: Boolean, size: IntSize): MistLight? {
    val copy = rememberGraphicsLayer()
    val near = rememberGraphicsLayer()
    val far = rememberGraphicsLayer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val view = LocalView.current
    val optics = behind?.optics ?: MistOptics.ROOM
    val seen = misty && size.width >= 2 && size.height >= 2
    val looks = seen && optics != MistOptics.ROOM
    val cell = CELL_DP * density.density
    val light = remember(copy, cell, looks) { MistLight(copy.takeIf { looks }, cell) }
    DisposableEffect(behind, looks, size, density, direction, view) {
        if (behind == null || !looks) return@DisposableEffect onDispose { }
        behind.watch()
        val tiny = IntSize(ceil(size.width / cell / FAR).toInt(), ceil(size.height / cell / FAR).toInt())
        val small = IntSize(tiny.width * FAR, tiny.height * FAR)
        val shaders = optics == MistOptics.SHADER && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        if (shaders) {
            val seenPart = Size(size.width / cell, size.height / cell)
            val (nearest, wider) = Mist.SPREAD.first() to Mist.SPREAD.drop(1)
            // what the way down to the tiny copy and back up has already blurred is taken off
            far.renderEffect = effect(Mist.blurShader(wider.map { Mist.Spread(sqrt(it.dp * it.dp - DOWN_AND_UP) / (CELL_DP * FAR), it.part) }), tiny.toSize())
            far.alpha = 1f - nearest.part
            // the nearest blur is made last, over the far light too, which does not mind: a pass less in every frame
            copy.renderEffect = effect(Mist.lightShader(Mist.Spread(nearest.dp / CELL_DP, 1f)), seenPart) { setFloatUniform("cell", CELL_DP) }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) copy.renderEffect = plainMist()
        val beforeFrame = ViewTreeObserver.OnPreDrawListener {
            behind.layer?.let { screen ->
                val first = if (shaders) near else copy
                first.record(density, direction, small) { scale(1 / cell, Offset.Zero) { drawLayer(screen) } }
                if (shaders) {
                    far.record(density, direction, tiny) { scale(1f / FAR, Offset.Zero) { drawLayer(near) } }
                    copy.record(density, direction, small) { drawLayer(near); scale(FAR.toFloat(), Offset.Zero) { drawLayer(far) } }
                }
            }
            true
        }
        view.viewTreeObserver.addOnPreDrawListener(beforeFrame)
        onDispose {
            view.viewTreeObserver.removeOnPreDrawListener(beforeFrame)
            behind.unwatch()
        }
    }
    return light.takeIf { seen }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun effect(shader: String, size: Size, more: RuntimeShader.() -> Unit = {}) =
    RenderEffect.createRuntimeShaderEffect(RuntimeShader(shader).apply { setFloatUniform("size", size.width, size.height); more() }, "content").asComposeRenderEffect()

/** Android 12, without shaders: the system's blurs near, wider and widest, added up, and the light as a colour matrix. */
@RequiresApi(Build.VERSION_CODES.S)
private fun plainMist(): androidx.compose.ui.graphics.RenderEffect {
    val spread = Mist.SPREAD.map { s ->
        // the system counts a blur by its radius: sigma = radius / √3 + 0.5
        val radius = ((s.dp / CELL_DP - 0.5f) * 1.7320508f).coerceAtLeast(0.1f)
        val part = ColorMatrix().apply { setScale(s.part, s.part, s.part, 1f) }
        RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(part), RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP))
    }.reduce { a, b -> RenderEffect.createBlendModeEffect(a, b, AndroidBlendMode.PLUS) }
    return RenderEffect.createChainEffect(RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(Mist.matrix())), spread).asComposeRenderEffect()
}

/** The suspension: how much water is in each pixel, over the whole screen. Only its alpha counts. */
private val mistGrain: ShaderBrush by lazy {
    val tile = Bitmap.createBitmap(TILE, TILE, Bitmap.Config.ALPHA_8)
    tile.copyPixelsFromBuffer(ByteBuffer.wrap(Mist.grain(TILE, seed = 7)))
    ShaderBrush(BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT))
}

/** The light of the mist, before the water is taken into account ([drawWaterGrain]); its layer is added to the screen. */
internal fun DrawScope.drawMistLight(light: MistLight) {
    if (light.copy == null) drawRect(ROOM_LIGHT)
    else scale(light.cell, Offset.Zero) { drawLayer(light.copy) }
}

/** How much water there is everywhere: what the light is multiplied by. */
internal fun DrawScope.drawWaterGrain() = drawRect(mistGrain)

/** A layer that multiplies what lies under it: kept as a picture while the light under it changes with every frame. */
internal fun Modifier.multiplies(): Modifier = graphicsLayer { compositingStrategy = LayerCompositing.Offscreen; blendMode = BlendMode.DstIn }

private val ROOM_LIGHT = Mist.shine(0f, 0f, 0f).let { (r, g, b) -> Color(r, g, b) }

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
private const val CELL_DP = 2f
/** the light that spreads far is counted on a copy so many times smaller still */
private const val FAR = 4
/** the square of the blur, in dp, that the way to that copy and back makes by itself */
private const val DOWN_AND_UP = 20f
private const val TILE = 512
