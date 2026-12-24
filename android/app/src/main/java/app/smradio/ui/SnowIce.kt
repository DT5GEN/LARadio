package app.smradio.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.Paint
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

/**
 * The ice of the flakes: a crystal is some eighty lines, so each stage of its melting is drawn once and kept. Only how
 * much ice there is, without a colour: a byte for a pixel, some seven megabytes for all of them.
 */
internal class IcePictures(private val density: Float) {
    private val made = HashMap<Int, ImageBitmap>()
    private val gone = HashMap<Int, ImageBitmap>()

    fun of(pattern: Int, melt: Float): ImageBitmap = at(pattern, (melt * STAGES).toInt())

    /** the ice of a stage, 0..[STAGES] */
    fun at(pattern: Int, stage: Int): ImageBitmap = stage.coerceIn(0, STAGES).let { s ->
        made.getOrPut(pattern * (STAGES + 1) + s) { draw(pattern, s / STAGES.toFloat()) }
    }

    /** what the ice of a stage loses until the next one */
    fun lost(pattern: Int, stage: Int): ImageBitmap = gone.getOrPut(pattern * (STAGES + 1) + stage.coerceIn(0, STAGES)) {
        draw(pattern, stage / STAGES.toFloat()).also { Canvas(it).drawImage(at(pattern, stage + 1), Offset.Zero, Paint().apply { blendMode = BlendMode.DstOut }) }
    }

    private fun draw(pattern: Int, melt: Float): ImageBitmap {
        val r = BIG * density
        val side = ceil(r * ROOM * 2).toInt()
        val picture = ImageBitmap(side, side, ImageBitmapConfig.Alpha8)
        CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, Canvas(picture), Size(side.toFloat(), side.toFloat())) {
            SnowCrystal.draw(pattern, melt) { x0, y0, x1, y1, width ->
                drawLine(Snow, center + Offset(x0, y0) * r, center + Offset(x1, y1) * r, (width * r).coerceAtLeast(density * 0.45f), StrokeCap.Round)
            }
        }
        return picture
    }

    companion object {
        const val STAGES = 24
        /** the pictures are for the biggest flake, dp */
        private const val BIG = LiveDrops.FLAKE_MAX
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
            drawIce(pictures, f.pattern, f.melt, half * 2, (0.92f - 0.5f * far).coerceIn(0f, 1f))
        }
    }
}

/**
 * A crystal round the origin, [side] pixels. Between two stages of its melting the next one is seen, and what it has
 * lost since the one before fades away: on a big flake a step from one to the other would catch the eye.
 */
internal fun DrawScope.drawIce(pictures: IcePictures, pattern: Int, melt: Float, side: Float, alpha: Float) {
    val at = melt * IcePictures.STAGES
    val stage = at.toInt()
    val px = side.roundToInt()
    fun put(ice: ImageBitmap, alpha: Float) =
        drawImage(ice, dstOffset = IntOffset(-px / 2, -px / 2), dstSize = IntSize(px, px), alpha = alpha, colorFilter = WhiteIce, filterQuality = FilterQuality.Medium)
    put(pictures.at(pattern, stage + 1), alpha)
    put(pictures.lost(pattern, stage), alpha * (1 - (at - stage)))
}

/** The water round a melting flake drawn as the drops are ([drawDrop]). */
internal fun DrawScope.drawFlakeWater(live: LiveGlass, look: DropLook) {
    for (f in live.drops.flakes) if (f.landed) drawDrop(live.turn, LiveDrops.Drop(f.x, f.y, f.water), look)
}

private val Snow = Color(0xFFEAF6FF)
private val WhiteIce = ColorFilter.tint(Snow)
