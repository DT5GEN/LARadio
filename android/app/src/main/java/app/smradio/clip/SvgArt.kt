package app.smradio.clip

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.PathParser
import androidx.core.graphics.toColorInt
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream

/**
 * The drawings of the icon, in named groups. Only what those files have: paths, circles, rectangles, gradients, groups
 * that are moved and turned; the same picture is drawn at any size.
 */
internal class SvgArt private constructor(private val groups: Map<String, List<Shape>>, private val gradients: Map<String, Gradient>) {
    /** [style]: the attributes that are not about the form */
    private class Shape(val path: Path, val style: Map<String, String>)

    private class Gradient(val radial: Boolean, val at: List<Float>, val ownUnits: Boolean, val stops: List<Pair<Float, Int>>)

    /** Nothing when there is no such thing: the night has no sun. */
    fun draw(canvas: Canvas, group: String) = groups[group].orEmpty().forEach { draw(canvas, it) }

    fun has(group: String): Boolean = group in groups

    /** Another form in the colours of the shape [index] of [group]. */
    fun drawLike(canvas: Canvas, group: String, index: Int, path: String) = draw(canvas, Shape(pathOf(path), groups.getValue(group)[index].style))

    /** The colour a gradient ends with. */
    fun lastColor(gradient: String): Int = gradients.getValue(gradient).stops.last().second

    /** The whole frame is filled with a gradient of its own height. */
    fun fill(canvas: Canvas, gradient: String, area: RectF) = canvas.drawRect(area, Paint().apply { shader = shader(gradient, area) })

    private fun draw(canvas: Canvas, shape: Shape) {
        val s = shape.style
        val alpha = ((s["opacity"]?.toFloat() ?: 1f) * 255).toInt()
        fun paint(of: String): Paint? {
            if (of == "none") return null
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            if (of.startsWith("url(")) p.shader = shader(of.substring(5, of.length - 1), RectF().also { shape.path.computeBounds(it, true) }) else p.color = of.toColorInt()
            p.alpha = alpha
            return p
        }
        paint(s["fill"] ?: "#000000")?.let { canvas.drawPath(shape.path, it) }
        paint(s["stroke"] ?: "none")?.let {
            it.style = Paint.Style.STROKE
            it.strokeWidth = s["stroke-width"]?.toFloat() ?: 1f
            if (s["stroke-linecap"] == "round") { it.strokeCap = Paint.Cap.ROUND; it.strokeJoin = Paint.Join.ROUND }
            canvas.drawPath(shape.path, it)
        }
    }

    private fun shader(id: String, bounds: RectF): Shader {
        val g = gradients.getValue(id)
        val colors = g.stops.map { it.second }.toIntArray()
        val places = g.stops.map { it.first }.toFloatArray()
        val shader = if (g.radial) RadialGradient(0.5f, 0.5f, 0.5f, colors, places, Shader.TileMode.CLAMP)
        else LinearGradient(g.at[0], g.at[1], g.at[2], g.at[3], colors, places, Shader.TileMode.CLAMP)
        if (!g.ownUnits) shader.setLocalMatrix(Matrix().apply { setScale(bounds.width(), bounds.height()); postTranslate(bounds.left, bounds.top) })
        return shader
    }

    companion object {
        /** "translate(1 2) rotate(3)": the last one is the first that is done. */
        private fun moved(text: String): Matrix = Matrix().apply {
            for (m in Regex("""(\w+)\(([^)]*)\)""").findAll(text)) {
                val v = m.groupValues[2].trim().split(Regex("[ ,]+")).map { it.toFloat() }
                when (m.groupValues[1]) { "translate" -> preTranslate(v[0], v.getOrElse(1) { 0f }); "scale" -> preScale(v[0], v.getOrElse(1) { v[0] }); "rotate" -> preRotate(v[0]) }
            }
        }

        private fun pathOf(d: String): Path = PathParser.createPathFromPathData(d)

        fun read(from: InputStream): SvgArt {
            val xml = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(from, "UTF-8") }
            val groups = LinkedHashMap<String, MutableList<Shape>>()
            val gradients = HashMap<String, Gradient>()
            var group = ""
            /** where the groups inside of a named one are, and what they say for everything in them */
            val open = ArrayDeque<Pair<Matrix, Map<String, String>>>()
            var gradient = ""
            var stops = ArrayList<Pair<Float, Int>>()
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType == XmlPullParser.END_TAG && xml.name == "g") open.removeLast()
                if (xml.eventType != XmlPullParser.START_TAG) continue
                val a = (0 until xml.attributeCount).associate { xml.getAttributeName(it) to xml.getAttributeValue(it) }
                val place = Matrix(open.lastOrNull()?.first ?: Matrix()).apply { a["transform"]?.let { preConcat(moved(it)) } }
                fun n(name: String) = a[name]?.toFloat() ?: 0f
                fun shape(path: Path) {
                    val style = open.lastOrNull()?.second.orEmpty() + a
                    if (!place.isIdentity) path.transform(place)
                    val scale = place.mapRadius(1f)
                    groups.getOrPut(group) { ArrayList() }.add(Shape(path, if (scale == 1f) style else style + ("stroke-width" to ((style["stroke-width"]?.toFloat() ?: 1f) * scale).toString())))
                }
                when (xml.name) {
                    "g" -> { a["id"]?.let { group = it }; open += place to open.lastOrNull()?.second.orEmpty() + (a - "id" - "transform") }
                    "linearGradient", "radialGradient" -> {
                        gradient = a.getValue("id")
                        stops = ArrayList()
                        gradients[gradient] = Gradient(xml.name == "radialGradient", listOf(n("x1"), n("y1"), n("x2"), n("y2")), a["gradientUnits"] == "userSpaceOnUse", stops)
                    }
                    "stop" -> {
                        val solid = a.getValue("stop-color").toColorInt()
                        val alpha = ((a["stop-opacity"]?.toFloat() ?: 1f) * 255).toInt()
                        stops += n("offset") to (solid and 0xFFFFFF or (alpha shl 24))
                    }
                    "path" -> shape(pathOf(a.getValue("d")))
                    "circle" -> shape(Path().apply { addCircle(n("cx"), n("cy"), n("r"), Path.Direction.CW) })
                    "ellipse" -> shape(Path().apply { addOval(n("cx") - n("rx"), n("cy") - n("ry"), n("cx") + n("rx"), n("cy") + n("ry"), Path.Direction.CW) })
                    "rect" -> shape(Path().apply { addRoundRect(n("x"), n("y"), n("x") + n("width"), n("y") + n("height"), n("rx"), n("rx"), Path.Direction.CW) })
                }
            }
            return SvgArt(groups, gradients)
        }
    }
}
