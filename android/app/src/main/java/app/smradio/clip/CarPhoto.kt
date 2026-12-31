package app.smradio.clip

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.graphics.scale
import kotlin.math.max
import kotlin.math.roundToInt

/** From a photo to the picture of a car with a white line around it (D-263). */
internal object CarPhoto {
    /** An upright photo of about [SIDE] points, in memory only. */
    fun read(context: Context, uri: Uri): Bitmap? {
        val b = OwnMedia.picture(context, uri, SIDE)?.first ?: return null
        val k = SIDE / max(b.width, b.height).toFloat()
        val small = if (k < 1) b.scale((b.width * k).roundToInt(), (b.height * k).roundToInt()) else b
        return if (small.config == Bitmap.Config.ARGB_8888) small else small.copy(Bitmap.Config.ARGB_8888, false)
    }

    /** What is seen of a picture that has no background; null: it has one. */
    fun cut(photo: Bitmap): CutMask? {
        if (!photo.hasAlpha()) return null
        val step = max(1, max(photo.width, photo.height) / 100)
        val some = ArrayList<Int>()
        for (y in 0 until photo.height step step) for (x in 0 until photo.width step step) some += Color.alpha(photo[x, y])
        if (!cutAlready(some.toIntArray())) return null
        val row = IntArray(photo.width)
        return CutMask(photo.width, photo.height).also { m -> for (y in 0 until m.height) { photo.getPixels(row, 0, m.width, 0, y, m.width, 1); for (x in 0 until m.width) m[x, y] = Color.alpha(row[x]) } }
    }

    /** The car out of [photo] by [mask], as big as it is needed; null: there is nothing in it. */
    fun make(photo: Bitmap, mask: CutMask, id: String, ground: ClipTheme): Pair<MyCar, Bitmap>? {
        val box = mask.box ?: return null
        if (box.width < LEAST || box.height < LEAST) return null
        val k = (WIDE / box.width.toFloat()).coerceAtMost(1f).coerceAtMost(WIDE / box.height.toFloat())
        val car = createBitmap(box.width, box.height)
        val row = IntArray(box.width)
        for (y in 0 until box.height) {
            photo.getPixels(row, 0, box.width, box.left, box.top + y, box.width, 1)
            for (x in row.indices) row[x] = row[x] and 0xFFFFFF or (mask[box.left + x, box.top + y] shl 24)
            car.setPixels(row, 0, box.width, 0, y, box.width, 1)
        }
        val small = if (k < 1) car.scale((box.width * k).roundToInt(), (box.height * k).roundToInt()) else car
        val line = max(small.width, small.height) * LINE
        val pad = line.toInt() + 3
        val w = small.width + pad * 2
        val h = small.height + pad * 2
        val inside = IntArray(w * h)
        small.getPixels(inside, pad * w + pad, w, 0, 0, small.width, small.height)
        val own = CutMask(w, h, ByteArray(w * h) { (inside[it] ushr 24).toByte() })
        val lined = own.lined(line)
        for (i in inside.indices) {
            val all = lined.points[i].toInt() and 0xFF
            if (all == 0) { inside[i] = 0; continue }
            val part = (own.points[i].toInt() and 0xFF) / all.toFloat()
            fun mixed(shift: Int) = ((inside[i] shr shift and 0xFF) * part + 255 * (1 - part)).roundToInt().coerceIn(0, 255) shl shift
            inside[i] = (all shl 24) or mixed(16) or mixed(8) or mixed(0)
        }
        val out = createBitmap(w, h)
        out.setPixels(inside, 0, w, 0, 0, w, h)
        return MyCar(id, w, h, own.feet(), ground).sound() to out
    }

    const val SIDE = 2_000
    /** a car is seen at most so wide in a video */
    private const val WIDE = 1_100f
    /** the white line against the length of the car */
    private const val LINE = 0.0055f
    private const val LEAST = 24
}
