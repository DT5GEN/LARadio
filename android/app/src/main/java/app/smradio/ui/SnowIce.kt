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
import androidx.compose.ui.unit.toOffset
import app.smradio.weather.LiveDrops
import app.smradio.weather.SnowCrystal
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * The ice of the flakes: a crystal is some eighty lines, so all the stages of its melting are drawn once, on one sheet,
 * and the graphics card gets the sheet once too; a picture for each stage cost it half as much again as the whole
 * screen. Only how much ice there is, without a colour: a byte for a pixel, half a megabyte for a crystal.
 */
internal class IcePictures(private val density: Float) {
    private val r = BIG * density
    /** a side of one picture on the sheet */
    val cell = ceil(r * ROOM * 2).toInt()
    private val sheets = ConcurrentHashMap<Int, ImageBitmap>()

    /** Draws the sheets: a quarter of a second, not for the main thread. */
    fun prepare() { for (p in 0 until SnowCrystal.PATTERNS) sheets.getOrPut(p) { draw(p) } }

    /** null: not ready yet */
    fun sheet(pattern: Int): ImageBitmap? = sheets[pattern]

    /** where the ice of a stage, 0..[STAGES], is on the sheet, or what it loses until the next one */
    fun place(stage: Int, lost: Boolean): IntOffset {
        val i = stage.coerceIn(0, STAGES) + if (lost) STAGES + 1 else 0
        return IntOffset(i % COLUMNS * cell, i / COLUMNS * cell)
    }

    private fun draw(pattern: Int): ImageBitmap {
        val sheet = ImageBitmap(COLUMNS * cell, ((STAGES + 1) * 2 + COLUMNS - 1) / COLUMNS * cell, ImageBitmapConfig.Alpha8)
        val canvas = Canvas(sheet)
        val cut = Paint().apply { blendMode = BlendMode.DstOut }
        for (stage in 0..STAGES) {
            val ice = picture(pattern, stage)
            canvas.drawImage(ice, place(stage, lost = false).toOffset(), Paint())
            if (stage > 0) canvas.drawImage(ice, place(stage - 1, lost = true).toOffset(), cut)
            canvas.drawImage(ice, place(stage, lost = true).toOffset(), Paint())
        }
        return sheet
    }

    private fun picture(pattern: Int, stage: Int): ImageBitmap {
        val picture = ImageBitmap(cell, cell, ImageBitmapConfig.Alpha8)
        val size = Size(cell.toFloat(), cell.toFloat())
        CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, Canvas(picture), size) {
            SnowCrystal.draw(pattern, stage / STAGES.toFloat()) { x0, y0, x1, y1, width ->
                drawLine(Snow, center + Offset(x0, y0) * r, center + Offset(x1, y1) * r, (width * r).coerceAtLeast(density * 0.45f), StrokeCap.Round)
            }
        }
        return picture
    }

    companion object {
        const val STAGES = 24
        private const val COLUMNS = 7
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
    val sheet = pictures.sheet(pattern) ?: return
    val at = melt * IcePictures.STAGES
    val stage = at.toInt()
    val px = side.roundToInt()
    val cell = IntSize(pictures.cell, pictures.cell)
    fun put(from: IntOffset, alpha: Float) = drawImage(
        sheet, srcOffset = from, srcSize = cell, dstOffset = IntOffset(-px / 2, -px / 2), dstSize = IntSize(px, px),
        alpha = alpha, colorFilter = WhiteIce, filterQuality = FilterQuality.Low,
    )
    put(pictures.place(stage + 1, lost = false), alpha)
    put(pictures.place(stage, lost = true), alpha * (1 - (at - stage)))
}

/** The water round a melting flake drawn as the drops are ([drawDrop]). */
internal fun DrawScope.drawFlakeWater(live: LiveGlass, look: DropLook) {
    for (f in live.drops.flakes) if (f.landed) drawDrop(live.turn, LiveDrops.Drop(f.x, f.y, f.water), look)
}

private val Snow = Color(0xFFEAF6FF)
private val WhiteIce = ColorFilter.tint(Snow)
