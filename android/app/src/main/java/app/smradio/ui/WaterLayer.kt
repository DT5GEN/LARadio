package app.smradio.ui

import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import app.smradio.weather.GlassTurn
import app.smradio.weather.LiveDrops
import app.smradio.weather.WaterLens
import kotlin.math.ceil
import kotlin.math.hypot

/** The water to draw over the screen, [scale] times enlarged. */
internal class WaterPicture(val layer: GraphicsLayer, val scale: Float)

/**
 * The water of [live] as magnifying glasses over what lies [behind] ([WaterLens]); null while there is none ([wet]) and
 * before Android 13. The screen and the map of the water are drawn into one layer, one under the other, and its shader
 * bends the one by the other: so the picture in a drop is of the same frame as the screen. The drops that stand are kept
 * in a layer of their own, only those that move are drawn anew. All of it at [MAP_DP] pixels in a dp: at the full size
 * the glass took more video memory than the system keeps for an app, and textures were made anew in every frame.
 */
@Composable
internal fun waterLayer(behind: BehindGlass?, live: LiveGlass?, wet: Boolean, haze: Float, size: IntSize): WaterPicture? {
    val still = rememberGraphicsLayer()
    val both = rememberGraphicsLayer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val view = LocalView.current
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || behind?.optics != MistOptics.SHADER) return null
    val seen = wet && live != null && size.width >= 2 && size.height >= 2
    val part = (MAP_DP / density.density).coerceAtMost(1f)
    val map = IntSize(ceil(size.width * part).toInt(), ceil(size.height * part).toInt())
    val scale = density.density * part
    val brush = remember { DropBrush() }
    val lens = remember { RuntimeShader(WaterLens.lensShader) }
    DisposableEffect(seen, map, scale, haze) {
        if (seen) both.renderEffect = RenderEffect.createRuntimeShaderEffect(
            lens.apply {
                setFloatUniform("size", map.width.toFloat(), map.height.toFloat())
                setFloatUniform("px", scale)
                setFloatUniform("haze", haze)
            },
            "content",
        ).asComposeRenderEffect()
        onDispose { }
    }
    DisposableEffect(behind, live, seen, map, scale, density, direction, view) {
        if (live == null || !seen) return@DisposableEffect onDispose { }
        behind.watch()
        still.compositingStrategy = CompositingStrategy.Offscreen
        var stillAt = -1
        val beforeFrame = ViewTreeObserver.OnPreDrawListener {
            behind.layer?.let { screen ->
                if (stillAt != live.stillTick) { stillAt = live.stillTick; still.record(density, direction, map) { drawMap(live, brush, scale, running = false) } }
                both.record(density, direction, IntSize(map.width, map.height * 2 + WaterLens.GAP)) {
                    clipRect(right = map.width.toFloat(), bottom = map.height.toFloat()) { scale(part, Offset.Zero) { drawLayer(screen) } }
                    translate(top = map.height + WaterLens.GAP.toFloat()) { drawLayer(still); drawMap(live, brush, scale, running = true) }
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
    return remember(both, part) { WaterPicture(both, 1 / part) }.takeIf { seen }
}

/** Puts drops on the map. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class DropBrush {
    private val shader = RuntimeShader(WaterLens.dropShader)
    private val paint = Paint().apply { shader = this@DropBrush.shader; blendMode = android.graphics.BlendMode.PLUS }

    /** [r] in dp, the rest in pixels of the map, [scale] of them in a dp */
    fun draw(canvas: android.graphics.Canvas, x: Float, y: Float, r: Float, scale: Float, wayX: Float, wayY: Float, tall: Float, shape: Float) {
        val px = r * scale
        shader.setFloatUniform("at", x, y)
        shader.setFloatUniform("r", px)
        shader.setFloatUniform("size", (r / WaterLens.R_MAX).coerceAtMost(1f))
        shader.setFloatUniform("way", wayX, wayY)
        shader.setFloatUniform("tall", tall)
        shader.setFloatUniform("shape", shape)
        // set again: the paint keeps the shader as it was when it was given
        paint.shader = shader
        val far = px * WaterLens.SPREAD * 1.1f * tall + 1
        canvas.drawRect(x - far, y - far, x + far, y + far, paint)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun DrawScope.drawMap(live: LiveGlass, brush: DropBrush, scale: Float, running: Boolean) = drawIntoCanvas { c ->
    for (d in live.drops.drops) if (d.running == running) dropOnScreen(live.turn, d) { x, y, wayX, wayY, tall ->
        brush.draw(c.nativeCanvas, x * scale, y * scale, d.r, scale, wayX, wayY, tall, d.shape)
    }
    // the water that gathers round a melting flake
    if (!running) for (f in live.drops.flakes) if (f.landed) {
        brush.draw(c.nativeCanvas, live.turn.screenX(f.x, f.y) * scale, live.turn.screenY(f.x, f.y) * scale, f.water, scale, 0f, 1f, 1f, f.shape)
    }
}

/** Where a drop is on the screen (dp), where it runs and how much longer it is that way. */
internal inline fun dropOnScreen(turn: GlassTurn, d: LiveDrops.Drop, draw: (x: Float, y: Float, wayX: Float, wayY: Float, tall: Float) -> Unit) {
    val v = hypot(d.vx, d.vy)
    val x = turn.screenX(d.x, d.y)
    val y = turn.screenY(d.x, d.y)
    if (v < 1f) draw(x, y, 0f, 1f, 1f)
    else draw(x, y, turn.screenDx(d.vx, d.vy) / v, turn.screenDy(d.vx, d.vy) / v, 1f + (v / FAST).coerceAtMost(1f) * STRETCH)
}

/**
 * pixels of the lens and its map in a dp; textures are made in steps (2048, 3072, 4096 rows), and with two pixels a usual
 * phone, 830 dp high, needed the next one
 */
private const val MAP_DP = 1.8f
/** a drop that runs so fast (dp a second) is longest, by this part */
private const val FAST = 160f
private const val STRETCH = 0.5f
