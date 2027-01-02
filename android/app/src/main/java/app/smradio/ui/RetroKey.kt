package app.smradio.ui

import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** The paint of a key by the palette: dark when it is off, glowing when it is on, and the letters on both. */
internal enum class KeyPaint {
    GREEN, RED, AMBER;

    fun face(on: Boolean): Color = when (this) {
        GREEN -> if (on) Lit else lerp(Panel2, Muted, 0.28f)
        RED -> if (on) RED_ON else RED_OFF
        AMBER -> if (on) Sand else lerp(Panel2, Sand, 0.24f)
    }

    fun ink(on: Boolean): Color = when {
        on -> Bg
        this == GREEN -> lerp(Muted, TextMain, 0.35f)
        this == RED -> RED_ON
        else -> Sand
    }

    private companion object {
        val RED_ON = Color(0xFFFF5A4D)
        val RED_OFF = Color(0xFF4A1714)
    }
}

/**
 * A worn key of a cassette recorder: painted metal with a light edge above and a dark wall below. [on] or [pressed] it
 * is sunk: no wall, a shadow inside; [on] it glows too. It only draws: the tap and the words for TalkBack belong to the
 * one who places it. The metal is drawn once into a picture, the scratches come from [seed] and stay where they are.
 */
@Composable
internal fun RetroKey(
    on: Boolean,
    pressed: Boolean,
    shape: Shape,
    modifier: Modifier = Modifier,
    paint: KeyPaint = KeyPaint.GREEN,
    seed: Int = 1,
    travel: Dp = KEY_TRAVEL,
    content: @Composable BoxScope.(ink: Color) -> Unit,
) {
    val down by animateFloatAsState(if (on || pressed) 1f else 0f, tween(KEY_MS), label = "key")
    val face = paint.face(on)
    Box(
        modifier.drawWithCache {
            val step = travel.toPx()
            val cap = Size(size.width, size.height - step)
            val look = KeyLook(cap.width.roundToInt(), cap.height.roundToInt(), shape, face.toArgb(), on, seed, density)
            val metal = KeyMetal.of(look, this, layoutDirection)
            val pad = KeyMetal.ROOM.toPx()
            onDrawBehind {
                // the wall is what is seen of it below the cap
                drawImage(metal.wall, Offset(-pad, step - pad))
                translate(top = down * step) {
                    drawImage(metal.cap, Offset(-pad, -pad))
                    if (down > 0) drawImage(metal.shade, Offset(-pad, -pad), alpha = down)
                }
            }
        },
        Alignment.Center,
    ) {
        Box(Modifier.padding(bottom = travel).graphicsLayer { translationY = down * travel.toPx() }, Alignment.Center) { content(paint.ink(on)) }
    }
}

private data class KeyLook(val width: Int, val height: Int, val shape: Shape, val color: Int, val on: Boolean, val seed: Int, val density: Float)

/** The pictures of one key. */
private class KeyMetal(val wall: ImageBitmap, val cap: ImageBitmap, val shade: ImageBitmap) {
    private val bytes get() = listOf(wall, cap, shade).sumOf { it.asAndroidBitmap().allocationByteCount }

    companion object {
        /** around the key, for its glow */
        val ROOM = 8.dp
        private const val KEPT_BYTES = 12 * 1024 * 1024
        private val kept = object : LruCache<KeyLook, KeyMetal>(KEPT_BYTES) { override fun sizeOf(key: KeyLook, value: KeyMetal) = value.bytes }

        fun of(look: KeyLook, density: Density, direction: LayoutDirection): KeyMetal = kept.get(look) ?: draw(look, density, direction).also { kept.put(look, it) }

        private fun draw(look: KeyLook, density: Density, direction: LayoutDirection): KeyMetal {
            val size = Size(look.width.toFloat(), look.height.toFloat())
            val form = Path().apply { addOutline(look.shape.createOutline(size, direction, density)) }
            val room = with(density) { ROOM.toPx() }
            fun picture(what: DrawScope.() -> Unit): ImageBitmap {
                val image = ImageBitmap((size.width + 2 * room).roundToInt().coerceAtLeast(1), (size.height + 2 * room).roundToInt().coerceAtLeast(1))
                CanvasDrawScope().draw(density, direction, Canvas(image), Size(image.width.toFloat(), image.height.toFloat())) { translate(room, room, what) }
                return image
            }
            val color = Color(look.color)
            return KeyMetal(picture { wall(form, color, look.on) }, picture { cap(form, size, color, look.on, Random(look.seed)) }, picture { shade(form, size) })
        }

        private fun DrawScope.wall(form: Path, color: Color, on: Boolean) {
            if (on) for (i in 1..GLOW) drawPath(form, color.copy(alpha = 0.05f), style = Stroke(ROOM.toPx() * 1.8f * i / GLOW))
            drawPath(form, lerp(color, Color.Black, if (on) 0.6f else 0.68f))
            drawPath(form, Color.Black.copy(alpha = 0.55f), style = Stroke(1.dp.toPx()))
        }

        private fun DrawScope.cap(form: Path, size: Size, color: Color, on: Boolean, random: Random) = clipPath(form) {
            drawRect(Brush.verticalGradient(0f to lerp(color, Color.White, if (on) 0.1f else 0.14f), 0.45f to color, 1f to lerp(color, Color.Black, if (on) 0.1f else 0.3f), endY = size.height), size = size)
            if (on) drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), Offset(size.width / 2, size.height / 2), size.maxDimension * 0.6f), size = size)
            val dp = 1.dp.toPx()
            val area = size.width * size.height / (dp * dp)
            fun somewhere() = Offset(random.nextFloat() * size.width, random.nextFloat() * size.height)
            // the grain of the paint
            repeat((area / 5).toInt().coerceAtMost(4_000)) {
                drawRect((if (random.nextBoolean()) Color.White else Color.Black).copy(alpha = 0.03f + random.nextFloat() * 0.05f), somewhere(), Size(dp * 0.8f, dp * 0.8f))
            }
            // a few scratches
            repeat((area / 260).roundToInt().coerceIn(2, 16)) {
                val from = somewhere()
                val turn = (random.nextFloat() - 0.5f) * PI.toFloat() * 0.9f
                val long = (4 + random.nextFloat() * 12) * dp
                drawLine((if (on) Color.Black else Color.White).copy(alpha = 0.08f + random.nextFloat() * 0.14f), from, from + Offset(cos(turn) * long, sin(turn) * long), dp * (0.4f + random.nextFloat() * 0.5f))
            }
            // the paint has come off at the edge
            val edge = PathMeasure().apply { setPath(form, true) }
            val metal = lerp(color, Color(0xFFD8E4DC), 0.62f)
            repeat((edge.length / dp / 26).roundToInt().coerceIn(3, 14)) {
                val at = edge.getPosition(random.nextFloat() * edge.length)
                val wide = (0.8f + random.nextFloat() * 1.8f) * dp
                drawOval(metal.copy(alpha = 0.35f + random.nextFloat() * 0.35f), at - Offset(wide, wide * 0.6f), Size(wide * 2, wide * 1.2f))
            }
            drawPath(form, Brush.verticalGradient(0f to Color.White.copy(alpha = 0.5f), 0.35f to Color.White.copy(alpha = 0.1f), 1f to Color.Black.copy(alpha = 0.35f), endY = size.height), style = Stroke(1.6f * dp))
        }

        private fun DrawScope.shade(form: Path, size: Size) = clipPath(form) {
            for (i in 1..SHADE) drawPath(form, Color.Black.copy(alpha = 0.1f), style = Stroke(SHADE_WIDE.toPx() * 2 * i / SHADE))
            drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.34f), Color.Transparent), endY = (SHADE_WIDE * 2).toPx().coerceAtMost(size.height)), size = size)
        }

        private const val GLOW = 5
        private const val SHADE = 4
        private val SHADE_WIDE = 3.dp
    }
}

internal val KEY_TRAVEL = 2.5.dp
private const val KEY_MS = 80
