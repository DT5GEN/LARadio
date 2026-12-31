package app.smradio.clip

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import kotlin.math.ceil

/** The parts of a ready car, each as big as it is seen in the video (D-259). */
internal object CarArt {
    fun of(context: Context, place: CarPlace): Map<Pair<CarPart, Int>, ArtPicture> {
        val car = place.car as ClipCar
        fun read(name: String): Bitmap = context.assets.open("clip/$name.webp").use { checkNotNull(BitmapFactory.decodeStream(it)) { "no picture $name" } }
        fun part(top: Float, high: Float, draw: (Canvas) -> Unit): ArtPicture {
            val a = Area(0f, top * place.unit, place.width, (top + high) * place.unit)
            val b = createBitmap(ceil(a.width * ClipArt.SCALE).toInt(), ceil(a.height * ClipArt.SCALE).toInt())
            // in the points of the picture of the car
            draw(Canvas(b).apply { scale(b.width / car.wide.toFloat(), b.height / high); translate(0f, -top) })
            return ArtPicture(b, a)
        }
        val high = car.high.toFloat()
        val whole = RectF(0f, 0f, car.wide.toFloat(), high)
        val picture = read(car.name.lowercase())
        val out = HashMap<Pair<CarPart, Int>, ArtPicture>()
        out[CarPart.BODY to 0] = part(0f, high) { c ->
            c.drawBitmap(picture, null, whole, ClipArt.SMOOTH)
            // the wheels are seen through it, and stay when it goes down
            c.drawPath(wheels(car, 0f, 12f), Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
        }
        if (car.tyres.isNotEmpty()) out[CarPart.WHEELS to 0] = part(0f, high) { c -> c.clipPath(wheels(car, 9f, 22f)); c.drawBitmap(picture, null, whole, ClipArt.SMOOTH) }
        picture.recycle()
        val snow = read(car.name.lowercase() + "-snow")
        for (step in 1..ClipCar.STEPS) out[CarPart.SNOW to step] = part(car.snowTop.toFloat(), car.snowHigh.toFloat()) { c ->
            c.drawBitmap(snow, Rect(0, (step - 1) * car.snowHigh, car.wide, step * car.snowHigh), RectF(0f, car.snowTop.toFloat(), car.wide.toFloat(), (car.snowTop + car.snowHigh).toFloat()), ClipArt.SMOOTH)
        }
        snow.recycle()
        return out
    }

    /** The listener's own car, mirrored, turned and with its number covered. */
    fun own(context: Context, place: CarPlace): ArtPicture {
        val mine = checkNotNull(place.mine)
        val picture = checkNotNull(CarStore.picture(context, mine.id)) { "no picture of the own car" }
        val a = Area(0f, 0f, place.width, place.car.high * place.unit)
        val b = createBitmap(ceil(a.width * ClipArt.SCALE).toInt(), ceil(a.height * ClipArt.SCALE).toInt())
        val c = Canvas(b).apply { scale(b.width / place.car.wide.toFloat(), b.height / place.car.high.toFloat()) }
        draw(c, picture, mine)
        picture.recycle()
        return ArtPicture(b, a)
    }

    /** For the row of the cars in the window: as it is, but with its number covered. */
    fun small(picture: Bitmap, mine: MyCar, wide: Int): Bitmap {
        val b = createBitmap(wide, (wide * mine.high / mine.wide).coerceAtLeast(1))
        val c = Canvas(b)
        c.drawBitmap(picture, null, Rect(0, 0, b.width, b.height), ClipArt.SMOOTH)
        c.scale(b.width / mine.wide.toFloat(), b.height / mine.high.toFloat())
        mine.plate?.let { plate(c, it) }
        return b
    }

    /** In the points of its turned picture. */
    fun draw(c: Canvas, picture: Bitmap, mine: MyCar) {
        val by = Matrix()
        val corners = listOf(Spot(0f, 0f), Spot(mine.wide.toFloat(), 0f), Spot(mine.wide.toFloat(), mine.high.toFloat()), Spot(0f, mine.high.toFloat()))
        by.setPolyToPoly(flat(corners), 0, flat(corners.map(mine::turned)), 0, 3)
        by.preScale(mine.wide / picture.width.toFloat(), mine.high / picture.height.toFloat())
        c.drawBitmap(picture, by, ClipArt.SMOOTH)
        mine.turnedPlate?.let { plate(c, it) }
    }

    private fun flat(all: List<Spot>) = FloatArray(all.size * 2) { i -> all[i / 2].let { if (i % 2 == 0) it.x else it.y } }

    /** The number of the radio instead of that of the car. */
    fun plate(c: Canvas, at: List<Spot>) {
        val w = 520f
        val h = 120f
        val by = Matrix()
        if (!by.setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0, flat(at), 0, 4)) return
        val save = c.save()
        c.concat(by)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF6F6F0.toInt() }
        c.drawRect(0f, 0f, w, h, p)
        p.color = 0xFF14283C.toInt()
        p.style = Paint.Style.STROKE; p.strokeWidth = 8f
        c.drawRect(8f, 8f, w - 8, h - 8, p)
        p.style = Paint.Style.FILL; p.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); p.textSize = 84f; p.textAlign = Paint.Align.CENTER
        c.drawText(PLATE, w / 2, h / 2 + 30, p)
        c.restoreToCount(save)
    }

    private const val PLATE = "LA 102.3"

    /** The tyres, wider by [more]; their lower part, where nothing of the body is, by [below]. */
    private fun wheels(car: ClipCar, more: Float, below: Float): Path {
        fun oval(t: ClipCar.Tyre, by: Float) = Path().apply { addOval(t.x - t.halfWide - by, t.y - t.halfHigh - by, t.x + t.halfWide + by, t.y + t.halfHigh + by, Path.Direction.CW) }
        val all = Path()
        for (t in car.tyres) {
            all.op(oval(t, more), Path.Op.UNION)
            val foot = Path().apply { addRect(0f, t.y + t.halfHigh * 0.45f, car.wide.toFloat(), car.high + below, Path.Direction.CW) }
            all.op(oval(t, below).apply { op(foot, Path.Op.INTERSECT) }, Path.Op.UNION)
        }
        return all
    }
}
