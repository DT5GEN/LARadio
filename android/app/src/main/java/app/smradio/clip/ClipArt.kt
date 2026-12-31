package app.smradio.clip

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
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
import androidx.core.graphics.get
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import app.smradio.R
import app.smradio.playback.ArtworkText
import app.smradio.ui.UiPalette
import java.nio.ByteBuffer
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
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
    private val svg = context.assets.open("clip/${scene.theme.ground.name.lowercase()}.svg").use(SvgArt::read)
    private val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val segments = try { ResourcesCompat.getFont(context, R.font.dseg7_classic_bold) } catch (_: Exception) { null } ?: mono

    val back: ArtPicture = whole(opaque = true, ::drawBack)
    val body: ArtPicture = whole(opaque = false, ::drawBody)
    /** the player by itself, with the sand before the wheels of the car; null: it is in [body] */
    val player: ArtPicture? = scene.place?.let { place -> Area(0f, minOf(scene.boxY + 26 * scene.boxScale, place.ground - 10), ClipScene.WIDTH, ClipScene.HEIGHT).let { a -> ArtPicture(picture(a) { drawPlayer(it, place) }, a) } }
    val front: ArtPicture = whole(opaque = false, ::drawFront)
    /** the parts of the car around its left top corner; the snow by its steps */
    private var car: Map<Pair<CarPart, Int>, ArtPicture> = scene.place?.let { if (it.mine == null) CarArt.of(context, it) else own(context, it) }.orEmpty()
    private var mine: MyCar? = scene.mine?.drawing
    /** The listener's car is another one or stands in another way; everything around it is as it was. */
    fun take(context: Context, place: CarPlace) {
        val now = place.mine?.drawing ?: return
        if (now == mine) return
        val old = car
        car = own(context, place)
        mine = now
        old.values.forEach { it.bitmap.recycle() }
    }
    private fun own(context: Context, p: CarPlace): Map<Pair<CarPart, Int>, ArtPicture> {
        // it moves with the car: where it lies is counted from the car
        fun beside(draw: (Canvas) -> Unit): ArtPicture {
            val a = Area(-SIDE, p.car.stands.minOf { it.y } * p.unit - SIDE - p.width * 0.1f, p.width + SIDE, minOf(p.ground + SIDE, ClipScene.HEIGHT) - p.top)
            return ArtPicture(picture(a) { it.translate(-p.left, -p.top); draw(it) }, a)
        }
        return mapOf((CarPart.BODY to 0) to CarArt.own(context, p), (CarPart.SHADOW to 0) to beside { drawShadow(it, p) }, (CarPart.SAND to 0) to beside { drawFeet(it, p) })
    }
    fun car(part: CarPart, step: Int): ArtPicture = car.getValue(part to step)
    val cars: Set<Pair<CarPart, Int>> get() = car.keys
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

    fun release() { (listOf(back, body, front, wheel, lit) + cones + car.values + listOfNotNull(player) + listOfNotNull(if (darkness.isInitialized()) shade else null, if (screen.isInitialized()) lines else null)).forEach { it.bitmap.recycle() }; bits.release() }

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

    private fun drawBox(c: Canvas) {
        val s = scene.boxScale
        soft(c, Area(scene.boxX + 24 * s, scene.boxY + 60 * s, scene.boxX + 90 * s, scene.boxY + 90 * s), SHADOW_BLUR * s) { onPlayer(it) { svg.draw(this, "shadow") } }
        onPlayer(c) { svg.draw(this, "box") }
    }

    private fun drawBody(c: Canvas) {
        for (p in scene.ground) put(c, p)
        val place = scene.place
        if (place == null) drawBox(c) else {
            c.withTranslation(scene.sandX, scene.sandY) { scale(scene.sandScale, scene.sandScale); drawSand(this) }
            if (place.mine == null) drawShadow(c, place)
        }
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

    /** The wheels are not equally far: it is soft under the bottom and dark right under each wheel. What drifts hangs over its own snow. */
    private fun drawShadow(c: Canvas, p: CarPlace) {
        val far = if (p.mine == null) p.ground else p.y(p.car.stands.minOf { it.y })
        val room = Area(p.left - 6, far - p.width * 0.35f, p.left + p.width + 6, minOf(p.ground + 8, ClipScene.HEIGHT))
        if (p.car.stands.isEmpty()) return soft(c, room, 1.3f) { it.drawOval(p.left + p.width * 0.06f, p.ground - 5.1f, p.left + p.width * 0.94f, p.ground + 2.1f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x8010081E.toInt() }) }
        fun dark(part: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SHADOW; alpha = (part * 255).toInt() }
        soft(c, room, 0.6f) { it.drawPath(Path().apply { p.car.under.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(p.x(x), p.y(y)) else lineTo(p.x(x), p.y(y)) }; close() }, dark(0.68f)) }
        soft(c, room, 0.3f) { on -> for (w in p.car.stands) on.drawOval(p.x(w.x - w.half * 1.05f), p.y(w.y - w.half * 0.2f), p.x(w.x + w.half * 1.15f), p.y(w.y + w.half * 0.16f), dark(0.95f)) }
    }

    /** The colour of the sand between two places, as it is drawn already. */
    private fun sandAt(area: Area): Int {
        val all = ArrayList<Int>()
        var y = area.top
        while (y < area.bottom) {
            var x = area.left
            while (x < area.right) {
                val px = (x * SCALE).toInt().coerceIn(0, back.bitmap.width - 1); val py = (y * SCALE).toInt().coerceIn(0, back.bitmap.height - 1)
                all += body.bitmap[px, py].let { if (Color.alpha(it) == 255) it else back.bitmap[px, py] }
                x += 0.7f
            }
            y += 0.5f
        }
        fun middle(of: (Int) -> Int) = all.map(of).sorted()[all.size / 2]
        return Color.rgb(middle(Color::red), middle(Color::green), middle(Color::blue))
    }

    private fun lighter(color: Int, by: Float) = Color.rgb((Color.red(color) * by + 6).toInt().coerceAtMost(255), (Color.green(color) * by + 6).toInt().coerceAtMost(255), (Color.blue(color) * by + 6).toInt().coerceAtMost(255))

    private fun drawPlayer(c: Canvas, p: CarPlace) {
        if (p.mine == null) drawFeet(c, p)
        drawBox(c)
    }

    /** The wheels stand in the sand, not on it. */
    private fun drawFeet(c: Canvas, p: CarPlace) {
        if (p.car.stands.isNotEmpty()) {
            val sand = sandAt(Area(60f, minOf(p.ground + 3, ClipScene.HEIGHT - 2), 98f, minOf(p.ground + 7, ClipScene.HEIGHT)))
            for ((i, w) in p.car.stands.withIndex()) {
                fun x(t: Float) = p.x(w.x + t * w.half * 1.9f)
                val top = Path()
                for (k in 0..TURNS) {
                    val t = k * 2f / TURNS - 1
                    val high = (1 - t * t).pow(0.8f) * w.half * (0.25f + 0.04f * sin(t * 5 + i * 2.3f) + 0.02f * sin(t * 11 + i * 4.1f))
                    p.y(w.y + w.half * 0.05f - high).let { y -> if (k == 0) top.moveTo(x(t), y) else top.lineTo(x(t), y) }
                }
                val whole = Path(top).apply { for (k in TURNS downTo 0) { val t = k * 2f / TURNS - 1; lineTo(x(t), p.y(w.y + w.half * 0.05f + (1 - t * t) * w.half * 0.2f)) }; close() }
                c.drawPath(whole, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = sand })
                c.drawPath(top, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lighter(sand, 1.13f); style = Paint.Style.STROKE; strokeWidth = 0.22f; strokeCap = Paint.Cap.ROUND })
            }
        }
    }

    private fun drawSand(c: Canvas) {
        svg.draw(c, "sand")
        c.drawRect(-2f, 107.5f, 110f, 200f, Paint().apply { color = svg.lastColor("du2") })
    }

    /** What lies before the small player: a little hill it stands in, and on the pier the hat. */
    private fun drawHill(c: Canvas, p: CarPlace) {
        if (scene.theme.ground == ClipTheme.PIER && scene.look == ClipLook.COVER) onPlayer(c) { withTranslation(0f, -ON_COVER) { svg.draw(this, "gift") } }
        val x = p.boxLeft; val y = p.boxBase; val s = p.boxScale
        val path = Path().apply {
            moveTo(x - 4, y + 2); cubicTo(x + 2, y - 1.6f, x + 20 * s, y - 0.4f, x + 34 * s, y - 1.4f); cubicTo(x + 48 * s, y - 2.4f, x + 52 * s, y - 1, x + 58 * s, y + 2.4f)
            cubicTo(x + 40 * s, y + 4, x + 8 * s, y + 4, x - 4, y + 2); close()
        }
        val color = lighter(sandAt(Area(x + 4, y + 1, x + 50 * s, minOf(y + 4, ClipScene.HEIGHT))), if (scene.theme.ground == ClipTheme.DISCO) 1.4f else 1.12f)
        soft(c, Area(0f, y - 5, x + 60 * s, minOf(y + 6, ClipScene.HEIGHT)), 0.25f) { it.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }) }
    }

    private fun drawFront(c: Canvas) {
        scene.place?.let { return drawHill(c, it) }
        // the drawings of a feast are made for the player of the cover, which stands [ON_COVER] lower
        onPlayer(c) { withTranslation(0f, -ON_COVER) { svg.draw(this, "gift") } }
        onPlayer(c) { drawSand(this) }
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
        private const val SHADOW = 0xFF180A14.toInt()
        /** pieces of the edge of the sand before a wheel */
        private const val TURNS = 40
        /** around an own car, for its shadow and the sand */
        private const val SIDE = 8f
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
