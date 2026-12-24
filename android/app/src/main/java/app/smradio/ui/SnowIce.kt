package app.smradio.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import app.smradio.weather.LiveDrops
import app.smradio.weather.SnowCrystal
import kotlin.math.ceil
import kotlin.math.roundToInt

/** The ice of the flakes: a crystal is some eighty lines, so each stage of its melting is drawn once and kept. */
internal class IcePictures(private val density: Float) {
    private val made = HashMap<Int, ImageBitmap>()

    fun of(pattern: Int, melt: Float): ImageBitmap {
        val stage = (melt * STAGES).roundToInt().coerceIn(0, STAGES)
        return made.getOrPut(pattern * (STAGES + 1) + stage) { draw(pattern, stage / STAGES.toFloat()) }
    }

    private fun draw(pattern: Int, melt: Float): ImageBitmap {
        val r = BIG * density
        val side = ceil(r * ROOM * 2).toInt()
        val picture = ImageBitmap(side, side)
        CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, Canvas(picture), Size(side.toFloat(), side.toFloat())) {
            SnowCrystal.draw(pattern, melt) { x0, y0, x1, y1, width ->
                drawLine(Snow, center + Offset(x0, y0) * r, center + Offset(x1, y1) * r, (width * r).coerceAtLeast(density * 0.45f), StrokeCap.Round)
            }
        }
        return picture
    }

    companion object {
        private const val STAGES = 12
        /** the pictures are for the biggest flake, dp */
        private const val BIG = 7f
        /** room for the twigs that reach further than the tip */
        const val ROOM = 1.25f
    }
}

/** The ice over its water, of those that lie ([landed]) or those that still fall: they come nearer and get sharper. */
internal fun DrawScope.drawFlakes(live: LiveGlass, landed: Boolean) {
    if (live.drops.flakes.isEmpty()) return
    val pictures = live.icePictures(density)
    val turned = live.turn.degrees
    for (f in live.drops.flakes) if (f.landed == landed) {
        val far = 1f - f.near
        val half = f.r * density * IcePictures.ROOM * (1f + 0.5f * far)
        val x = live.turn.screenX(f.x, f.y) * density
        val y = live.turn.screenY(f.x, f.y) * density
        withTransform({
            translate(x, y)
            rotate(f.angle + turned, Offset.Zero)
        }) {
            val side = (half * 2).roundToInt()
            drawImage(
                pictures.of(f.pattern, f.melt), dstOffset = IntOffset(-side / 2, -side / 2), dstSize = IntSize(side, side),
                alpha = (0.92f - 0.5f * far).coerceIn(0f, 1f), filterQuality = FilterQuality.Medium,
            )
        }
    }
}

/** The water round a melting flake where there is no shader to bend the screen ([waterLayer]). */
internal fun DrawScope.drawFlakeWater(live: LiveGlass, water: Boolean) {
    for (f in live.drops.flakes) if (f.landed) drawDrop(live.turn, LiveDrops.Drop(f.x, f.y, f.water), water)
}

private val Snow = Color(0xFFEAF6FF)
