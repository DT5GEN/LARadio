package app.smradio.clip

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import kotlin.math.roundToInt

/** One frame of the video as a picture, for the window: the same sprites as in the video, without the graphics processor. */
internal object ClipStill {
    /** [own]: a frame of the listener's video, upright; [part]: what is seen of it. */
    fun draw(art: ClipArt, sprites: List<Sprite>, width: Int, own: Bitmap? = null, part: Area = Area(0f, 0f, 1f, 1f)): Bitmap {
        val scale = width / ClipScene.WIDTH
        val out = createBitmap(width, (ClipScene.HEIGHT * scale).roundToInt())
        val c = Canvas(out)
        c.scale(scale, scale)
        for (s in sprites) when (s) {
            is Sprite.Still -> put(c, when (s.what) { Layer.BACK -> art.back; Layer.BODY -> art.body; Layer.FRONT -> art.front })
            is Sprite.Wheel -> put(c, art.wheel, Matrix().apply { setRotate(s.degrees); postScale(s.scale, s.scale); postTranslate(s.x, s.y) })
            is Sprite.Cone -> put(c, art.cones[s.index], Matrix().apply { setScale(s.scale, s.scale); postTranslate(s.x, s.y) })
            is Sprite.Stick -> c.drawLine(s.x1, s.y1, s.x2, s.y2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = art.stick; strokeWidth = s.width; strokeCap = Paint.Cap.ROUND })
            is Sprite.Lit -> {
                val a = art.lit.area
                val k = ClipArt.SCALE
                val from = Rect(((s.area.left - a.left) * k).roundToInt(), ((s.area.top - a.top) * k).roundToInt(), ((s.area.right - a.left) * k).roundToInt(), ((s.area.bottom - a.top) * k).roundToInt())
                c.drawBitmap(art.lit.bitmap, from, s.area.rect(), ClipArt.SMOOTH)
            }
            is Sprite.Shade -> c.drawBitmap(art.shade.bitmap, null, s.area.rect(), seen(s.shown))
            is Sprite.Words -> art.words(s.card).let { b -> c.drawBitmap(b, null, s.area.rect(), seen(s.shown)); b.recycle() }
            is Sprite.Video -> {
                c.drawRect(s.window.rect(), Paint().apply { color = 0xFF000000.toInt() })
                if (own != null) c.drawBitmap(own, Rect((part.left * own.width).roundToInt(), (part.top * own.height).roundToInt(), (part.right * own.width).roundToInt(), (part.bottom * own.height).roundToInt()), s.window.rect(), ClipArt.SMOOTH)
            }
        }
        return out
    }

    private fun seen(part: Float) = Paint(ClipArt.SMOOTH).apply { alpha = (part * 255).roundToInt() }

    private fun put(c: Canvas, p: ArtPicture, by: Matrix? = null) {
        val at = c.save()
        if (by != null) c.concat(by)
        c.drawBitmap(p.bitmap, null, p.area.rect(), ClipArt.SMOOTH)
        c.restoreToCount(at)
    }

    private fun Area.rect() = RectF(left, top, right, bottom)
}

/** The frames for the window. The drawings and the listener's picture are kept between two of them: a finger moves the video. */
internal class ClipStills(private val context: Context) {
    private var art: ClipArt? = null
    private var known: Any? = null
    private var own: Pair<OwnMedia, Bitmap?>? = null

    @Synchronized
    fun of(order: ClipOrder): Bitmap {
        val scene = order.style.scene
        val key = Triple(scene.look to scene.words, scene.song, order.style.night to order.style.palette) to order.words
        if (key != known) { art?.release(); art = ClipArt(context, order.style, order.words); known = key }
        if (own?.first != order.own) own = order.own?.let { it to OwnMedia.still(context, it, OWN) }
        val picture = own?.second
        val part = order.own?.let { o -> scene.window?.let { VideoFit.part(o.width, o.height, it, order.shift) } } ?: Area(0f, 0f, 1f, 1f)
        return ClipStill.draw(art!!, scene.at(0f, BARS, 0f, listOfNotNull(order.sung.sample?.let { SungLines.Seen(it, 1f) })), WIDTH, picture, part)
    }

    private companion object {
        const val WIDTH = 540
        const val OWN = 960
        /** a sound that could be */
        val BARS = FloatArray(SoundMotion.BARS) { 0.35f + 0.55f * (((it * 7) % 11) / 10f) }
    }
}
