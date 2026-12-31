package app.smradio.clip

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import kotlin.math.ceil

/** The small pictures of a feast, each drawn once, and all of them on one sheet for the graphics processor (D-258). */
internal class ClipBits(private val svg: SvgArt) {
    /** [area]: around the zero of the drawing; [blur]: units */
    private class Form(val area: Area, val scale: Float = ClipArt.SCALE, val blur: Float = 0f, /** drawn once more over what is out of focus */ val sharp: Boolean = false, val count: Int = 1)

    private val pictures = HashMap<Pair<Bit, Int>, ArtPicture>()
    fun of(bit: Bit, kind: Int): ArtPicture = pictures.getOrPut(bit to kind) { draw(bit, kind) }

    private fun name(bit: Bit, kind: Int): String = when (bit) { Bit.SPOT -> "dot"; Bit.BULB, Bit.BURST -> bit.name.lowercase() + kind; else -> bit.name.lowercase() }

    private fun draw(bit: Bit, kind: Int): ArtPicture {
        val f = FORMS.getValue(bit)
        val b = createBitmap(ceil(f.area.width * f.scale).toInt(), ceil(f.area.height * f.scale).toInt())
        fun put(on: Bitmap) = Canvas(on).run { scale(f.scale, f.scale); withTranslation(-f.area.left, -f.area.top) { svg.draw(this, name(bit, kind)) } }
        put(b)
        val out = if (f.blur > 0) ClipArt.blurred(b, f.blur * f.scale) else b
        if (f.sharp) put(out)
        return ArtPicture(out, f.area)
    }

    /** All of them together; [places]: 0..1 of it. */
    class Sheet(val bitmap: Bitmap, val places: Map<Pair<Bit, Int>, Pair<Area, Area>>)

    fun sheet(): Sheet {
        val all = FORMS.flatMap { (bit, f) -> List(f.count) { bit to it } }.filter { svg.has(name(it.first, it.second)) }.map { it to of(it.first, it.second) }.sortedByDescending { it.second.bitmap.height }
        var x = 0; var y = 0; var high = 0
        val at = all.map { (_, p) ->
            if (x + p.bitmap.width + EDGE > SHEET) { x = 0; y += high; high = 0 }
            (x to y).also { x += p.bitmap.width + EDGE; high = maxOf(high, p.bitmap.height + EDGE) }
        }
        val out = createBitmap(SHEET, y + high)
        val c = Canvas(out)
        val places = all.zip(at).associate { (one, where) ->
            val b = one.second.bitmap
            c.drawBitmap(b, where.first.toFloat(), where.second.toFloat(), null)
            one.first to (one.second.area to Area(where.first.toFloat() / SHEET, where.second.toFloat() / out.height, (where.first + b.width).toFloat() / SHEET, (where.second + b.height).toFloat() / out.height))
        }
        release()
        return Sheet(out, places)
    }

    fun release() { pictures.values.forEach { it.bitmap.recycle() }; pictures.clear() }

    private companion object {
        const val SHEET = 1024
        const val EDGE = 2
        const val LAMPS = 5
        fun around(x: Float, y: Float = x) = Area(-x, -y, x, y)
        val FORMS = mapOf(
            Bit.DOT to Form(around(1.2f), 20f), Bit.SPOT to Form(around(1.8f), blur = 0.2f), Bit.GLOW to Form(around(6f), 5f, blur = 1.1f), Bit.FLAKE to Form(around(1.3f), 20f), Bit.PAPER to Form(around(1.1f, 0.7f), 20f),
            Bit.TILE to Form(around(0.5f), 20f), Bit.BEAM to Form(Area(-2f, -8f, 98f, 8f), 4f, blur = 0.8f), Bit.BALL to Form(around(10.8f)), Bit.HOOK to Form(Area(-1.6f, -12.2f, 1.6f, -9.8f)),
            Bit.BULB to Form(around(1.3f, 1.7f), 20f, count = LAMPS), Bit.BURST to Form(Area(-13f, -13f, 13f, 14f), blur = 0.7f, sharp = true, count = 3), Bit.SLEIGH to Form(Area(-19f, -8f, 13f, 5f), 14f),
            Bit.BODY to Form(Area(-16f, 10f, 25f, 45f)), Bit.HEAD to Form(HEAD), Bit.WINK to Form(HEAD), Bit.GLASSES to Form(Area(-8.5f, -3.5f, 10.5f, 3.5f)), Bit.HAT to Form(Area(-12f, -17f, 19f, 4f)), Bit.MITT to Form(Area(-8f, -13f, 6f, 3f)),
        )
        private val HEAD get() = Area(-12.5f, -9f, 14f, 26f)
    }
}
