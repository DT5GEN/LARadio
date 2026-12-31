package app.smradio.clip

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import kotlin.math.ceil

/** The parts of a ready car, each as big as it is seen in the video (D-259). */
internal object CarArt {
    fun of(context: Context, place: CarPlace): Map<Pair<CarPart, Int>, ArtPicture> {
        val car = place.car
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
