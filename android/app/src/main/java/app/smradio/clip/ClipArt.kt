package app.smradio.clip

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import app.smradio.R
import app.smradio.playback.ArtworkText
import app.smradio.ui.UiPalette
import java.nio.ByteBuffer
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The words of the picture. [station]: its frequency or its name; [mark]: "from the air". */
data class ClipWords(val title: String, val artist: String?, val frequency: String?, val station: String, val mark: String)

/** The look of a video but for the sound and the listener's own picture. */
data class ClipStyle(val scene: ClipScene, val palette: UiPalette)

/** A picture and where it lies, in the units of [ClipScene]; a wheel and a cone lie around their own middle. */
internal class ArtPicture(val bitmap: Bitmap, val area: Area)

/**
 * The still pictures of a video, drawn once out of the drawings of the icon (D-243); then only the wheel, the speakers
 * and the bars move over them. [SCALE] points in a unit: 1080 × 1920.
 */
internal class ClipArt(context: Context, val style: ClipStyle, private val words: ClipWords) {
    private val scene = style.scene
    private val palette = style.palette
    private val svg = context.assets.open("clip/${scene.theme.name.lowercase()}.svg").use(SvgArt::read)
    private val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val segments = try { ResourcesCompat.getFont(context, R.font.dseg7_classic_bold) } catch (_: Exception) { null } ?: mono

    val back: ArtPicture = whole(opaque = true, ::drawBack)
    val body: ArtPicture = whole(opaque = false, ::drawBody)
    val front: ArtPicture = whole(opaque = false, ::drawFront)
    val wheel: ArtPicture = Area(-WHEEL_ROOM, -WHEEL_ROOM, WHEEL_ROOM, WHEEL_ROOM).let { a ->
        ArtPicture(blurred(picture(a) { it.withTranslation(-ClipScene.WHEEL_X, -ClipScene.WHEEL_Y) { svg.draw(this, "wheel") } }, BLUR * SCALE), a)
    }
    val cones: List<ArtPicture> = ClipScene.CONES.mapIndexed { i, ring ->
        val room = ring.part * CONE_ROOM
        val a = Area(-room, -room, room, room)
        // drawn as big as it gets, so that it is not blown up on the beat
        ArtPicture(picture(a, SCALE * scene.boxScale * 1.2f) { it.withTranslation(-ring.x, -ring.y) { svg.draw(this, "cone$i") } }, a)
    }
    val lit: ArtPicture = ClipScene.PANEL_BARS.let { Area(it.left, it.top + scene.barsDown, it.right, it.bottom + scene.barsDown) }.let { a -> ArtPicture(picture(a) { bars(it, off = false) }, a) }
    val stick: Int = STICK
    val bits = ClipBits(svg)
    /** the lines of the screen by themselves, for a look where something moves before the front */
    private val screen = lazy { Area(0f, 0f, ClipScene.WIDTH, ClipScene.HEIGHT).let { a -> ArtPicture(createBitmap(4, (a.height * SCALE).roundToInt()).also { b -> Canvas(b).run { scale(4 / a.width, SCALE); lines(this) } }, a) } }
    val lines: ArtPicture get() = screen.value
    /** a soft darkness that comes up from below, for the words over the video */
    val shade: ArtPicture get() = darkness.value
    private val darkness = lazy {
        Area(0f, 0f, 1f, 16f).let { a -> ArtPicture(picture(a) { it.drawRect(0f, 0f, a.right, a.bottom, Paint().apply { shader = LinearGradient(0f, 0f, 0f, a.bottom * 0.4f, 0, 0xB8000000.toInt(), Shader.TileMode.CLAMP) }) }, a) }
    }

    /** The lines of [card], drawn once when they come; it belongs to the one who asked. */
    fun words(card: SungLines.Card): Bitmap = picture(scene.lines ?: Area(0f, 0f, 1f, 1f)) { SungText.draw(it, card, scene.lines ?: return@picture, mono, palette.sand.toInt(), palette.lit.toInt()) }

    fun release() { (listOf(back, body, front, wheel, lit) + cones + listOfNotNull(if (darkness.isInitialized()) shade else null, if (screen.isInitialized()) lines else null)).forEach { it.bitmap.recycle() }; bits.release() }

    private fun whole(opaque: Boolean, draw: (Canvas) -> Unit) = Area(0f, 0f, ClipScene.WIDTH, ClipScene.HEIGHT).let { ArtPicture(picture(it, opaque = opaque, draw = draw), it) }

    private fun picture(area: Area, scale: Float = SCALE, opaque: Boolean = false, draw: (Canvas) -> Unit): Bitmap {
        val b = createBitmap((area.width * scale).roundToInt(), (area.height * scale).roundToInt())
        if (opaque) b.setHasAlpha(false)
        draw(Canvas(b).apply { scale(scale, scale); translate(-area.left, -area.top) })
        return b
    }

    /** Something out of focus, over what is drawn already. */
    private fun soft(canvas: Canvas, area: Area, sigma: Float, draw: (Canvas) -> Unit) {
        val b = blurred(picture(area, draw = draw), sigma * SCALE)
        canvas.drawBitmap(b, null, RectF(area.left, area.top, area.right, area.bottom), SMOOTH)
        b.recycle()
    }

    private fun drawBack(c: Canvas) {
        val hy = scene.horizon
        val up = hy - 57.5f
        svg.fill(c, "sk", RectF(0f, 0f, ClipScene.WIDTH, if (scene.look == ClipLook.COVER) ClipScene.HEIGHT else hy + 3))
        if (scene.look == ClipLook.COVER) svg.draw(c, "stars") else c.withSave { clipRect(0f, 0f, ClipScene.WIDTH, hy + 3); svg.draw(this, "stars") }
        c.withTranslation(scene.sunShift, up) { svg.draw(this, "sun") }
        for (p in scene.sky) put(c, p)
        c.withTranslation(0f, up) { svg.draw(this, "sea") }
        soft(c, Area(-3f, hy - 14, ClipScene.WIDTH + 3, hy + 14), BLUR) {
            for (n in -1..1) it.withTranslation(n * PIER, up) { svg.draw(this, "deck") }
        }
        val wheel = scene.wheel(0f)
        soft(c, Area(wheel.x - 12, wheel.y - 4, wheel.x + 12, wheel.y + 21), BLUR) {
            it.concat(Matrix().apply { setTranslate(-ClipScene.WHEEL_X, -ClipScene.WHEEL_Y); postScale(wheel.scale, wheel.scale); postTranslate(wheel.x, wheel.y) })
            svg.draw(it, "legs")
        }
        // in the look of a feast something stands behind the dunes, see [ClipScene.ground]
        if (scene.look == ClipLook.COVER) { if (!scene.theme.festive) c.withTranslation(0f, up) { svg.draw(this, "shore"); svg.draw(this, "dunes") } }
        else {
            val y = hy + 8
            val line = "M0,${y}C22,${y - 3} 40,${y - 1} 58,${y - 2.5}S92,${y - 4} 108,${y - 2}"
            svg.drawLike(c, "shore", 0, line + "V192H0Z")
            svg.drawLike(c, "shore", 1, line)
        }
    }

    private fun put(c: Canvas, p: Put) {
        fun draw(on: Canvas) = on.withTranslation(p.x, p.y) { scale(p.wide, p.high); translate(-p.fromX, -p.fromY); svg.draw(this, p.group) }
        if (p.blur == 0f) draw(c) else soft(c, Area(p.x - ROOM * p.wide, p.y - ROOM * p.high, p.x + ROOM * p.wide, p.y + ROOM * p.high), p.blur * p.wide, ::draw)
    }

    private fun wire(c: Canvas, g: Garland) {
        val path = Path().apply { for (i in 0..40) g.at(i / 40f).let { (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) } }
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = WIRE; style = Paint.Style.STROKE; strokeWidth = 0.55f })
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SOCKET }
        for (l in g.lit) c.drawRect(l.x - 0.45f * l.size, l.y - 1.7f * l.size, l.x + 0.45f * l.size, l.y - 0.8f * l.size, p)
    }

    private fun onPlayer(c: Canvas, draw: Canvas.() -> Unit) {
        val at = c.save()
        c.translate(scene.boxX, scene.boxY)
        c.scale(scene.boxScale, scene.boxScale)
        c.draw()
        c.restoreToCount(at)
    }

    private fun drawBody(c: Canvas) {
        val s = scene.boxScale
        for (p in scene.ground) put(c, p)
        soft(c, Area(scene.boxX + 24 * s, scene.boxY + 60 * s, scene.boxX + 90 * s, scene.boxY + 90 * s), SHADOW_BLUR * s) { onPlayer(it) { svg.draw(this, "shadow") } }
        onPlayer(c) { svg.draw(this, "box") }
        text(c, BRAND, 54f, scene.brandBase, scene.brandSize, palette.sand.toInt(), Paint.Align.CENTER, glow = true)
        if (scene.look == ClipLook.COVER) drawPanel(c) else drawFrame(c)
        scene.ledge?.let { put(c, it) }
        for (g in scene.garlands) wire(c, g)
    }

    private fun drawPanel(c: Canvas) {
        val p = scene.panel ?: return
        val r = RectF(p.left, p.top, p.right, p.bottom)
        c.drawRoundRect(r, 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.bg.toInt() and 0xFFFFFF or (0xD6 shl 24) })
        c.drawRoundRect(r, 4f, 4f, stroke(0.5f))
        val alone = words.artist.isNullOrBlank()
        text(c, words.title, 54f, p.top + if (alone) 13.5f else 10f, 5.6f, palette.text.toInt(), Paint.Align.CENTER, room = 82f)
        if (!alone) text(c, words.artist.orEmpty(), 54f, p.top + 17, 4.3f, palette.lit.toInt(), Paint.Align.CENTER, room = 82f)
        bars(c, off = true)
        val mark = text(c, "● ${words.mark}", 14f, p.bottom - 4, 3.4f, RED, Paint.Align.LEFT, room = 44f)
        station(c, 94f, p.bottom - 3.8f, 4.6f, room = 76f - mark)
    }

    private fun drawFrame(c: Canvas) {
        val f = scene.frame ?: return
        val w = scene.window ?: return
        val r = RectF(f.left, f.top, f.right, f.bottom)
        c.drawRoundRect(r, 4.5f, 4.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.panel.toInt() })
        c.drawRoundRect(r, 4.5f, 4.5f, stroke(1.1f))
        c.drawRoundRect(RectF(w.left, w.top, w.right, w.bottom), 2.5f, 2.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
        if (!scene.song) return
        val station = station(c, f.right - 4, f.bottom - 3.4f, 4.8f, room = f.width * 0.4f)
        val room = f.width - 8 - station - 3
        val alone = words.artist.isNullOrBlank()
        text(c, words.title, f.left + 4, f.bottom - if (alone) 4.4f else 6.6f, 3.9f, palette.text.toInt(), Paint.Align.LEFT, room = room)
        if (!alone) text(c, words.artist.orEmpty(), f.left + 4, f.bottom - 2.4f, 3f, palette.lit.toInt(), Paint.Align.LEFT, room = room)
    }

    /** The frequency in segment digits, or the name of a station that has none. Returns how wide it is. */
    private fun station(c: Canvas, right: Float, base: Float, size: Float, room: Float): Float {
        val digits = ArtworkText.of(words.frequency).digits
        return if (digits != null) text(c, digits, right, base, size, palette.sand.toInt(), Paint.Align.RIGHT, face = segments)
        else text(c, words.station, right, base, size * 0.75f, palette.sand.toInt(), Paint.Align.RIGHT, room = room)
    }

    private fun drawFront(c: Canvas) {
        // the drawings of a feast are made for the player of the cover, which stands [ON_COVER] lower
        onPlayer(c) { withTranslation(0f, -ON_COVER) { svg.draw(this, "gift") } }
        onPlayer(c) {
            svg.draw(this, "sand")
            drawRect(-2f, 107.5f, 110f, 200f, Paint().apply { color = svg.lastColor("du2") })
        }
        for (p in scene.before) put(c, p)
        if (!scene.theme.festive) lines(c)
    }

    private fun lines(c: Canvas) {
        val line = Paint().apply { color = 0x21000000 }
        var y = 0f
        while (y < ClipScene.HEIGHT) { c.drawRect(0f, y, ClipScene.WIDTH, y + 0.3f, line); y += 0.8f }
    }

    private fun bars(c: Canvas, off: Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until SoundMotion.BARS) for (j in 0 until ClipScene.SEGMENTS) {
            val a = scene.bar(i, j + 1)
            p.color = (if (j >= ClipScene.SEGMENTS * 0.72f) palette.sand else palette.lit).toInt()
            if (off) p.alpha = 33
            c.drawRect(a.left, a.top, a.right, a.top + 1, p)
        }
    }

    private fun stroke(width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.lit.toInt(); style = Paint.Style.STROKE; strokeWidth = width }

    /** One line; what is too long gets smaller first, then loses its end. Returns its width. */
    private fun text(c: Canvas, words: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align, room: Float = Float.MAX_VALUE, face: Typeface = mono, glow: Boolean = false): Float {
        // letters are laid out in points: tiny sizes are rounded by the system
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = size * SCALE; this.color = color; textAlign = align }
        val most = room * SCALE
        val wide = p.measureText(words)
        if (wide > most) p.textSize *= (most / wide).coerceAtLeast(SMALLEST)
        val shown = if (p.measureText(words) <= most) words else words.take(p.breakText(words, true, most - p.measureText("…"), null)).trimEnd() + "…"
        if (glow) p.setShadowLayer(BLUR * 4 * SCALE, 0f, 0f, color)
        val at = c.save()
        c.scale(1 / SCALE, 1 / SCALE)
        c.drawText(shown, x * SCALE, y * SCALE, p)
        c.restoreToCount(at)
        return p.measureText(shown) / SCALE
    }

    companion object {
        /** points of the video in a unit of [ClipScene] */
        const val SCALE = 10f
        const val BRAND = "Santa Monica Radio"
        private const val PIER = 77f
        private const val ON_COVER = 66f
        /** around the middle of something that is out of focus */
        private const val ROOM = 28f
        private const val WIRE = 0xFF10241A.toInt()
        private const val SOCKET = 0xFF1C3A2A.toInt()
        private const val BLUR = 0.55f
        private const val SHADOW_BLUR = 1.6f
        private const val WHEEL_ROOM = 20f
        /** half of the tallest rim, with a little air */
        private const val CONE_ROOM = 8.6f
        private const val SMALLEST = 0.7f
        private const val RED = 0xFFFF5A4E.toInt()
        private const val STICK = 0xFF67FF91.toInt()
        internal val SMOOTH = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

        /** Out of focus: three plain averages in a row are as good as a Gauss of [sigma] points. */
        internal fun blurred(b: Bitmap, sigma: Float): Bitmap {
            val w = b.width
            val h = b.height
            val r = ((sqrt(4 * sigma * sigma + 1) - 1) / 2).roundToInt().coerceAtLeast(1)
            val bytes = ByteArray(b.rowBytes * h)
            b.copyPixelsToBuffer(ByteBuffer.wrap(bytes))
            val one = IntArray(maxOf(w, h))
            fun line(start: Int, step: Int, n: Int) {
                var sum = 0
                for (i in 0 until n) one[i] = bytes[start + i * step].toInt() and 0xFF
                for (i in -r..r) sum += one.getOrZero(i, n)
                for (i in 0 until n) {
                    bytes[start + i * step] = (sum / (2 * r + 1)).toByte()
                    sum += one.getOrZero(i + r + 1, n) - one.getOrZero(i - r, n)
                }
            }
            repeat(3) {
                for (ch in 0..3) {
                    for (y in 0 until h) line(y * b.rowBytes + ch, 4, w)
                    for (x in 0 until w) line(x * 4 + ch, b.rowBytes, h)
                }
            }
            b.copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
            return b
        }

        private fun IntArray.getOrZero(i: Int, n: Int) = if (i in 0 until n) this[i] else 0
    }
}
