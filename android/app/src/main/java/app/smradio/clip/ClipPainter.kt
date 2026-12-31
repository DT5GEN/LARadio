package app.smradio.clip

import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** The picture in the window of the frame as the graphics processor has it. */
internal class OwnPicture(
    val texture: Int, /** comes from a decoder or the camera */ val outside: Boolean,
    /** 4 × 4, of the source itself */ val matrix: FloatArray = IDENTITY,
    /** how it has to be turned to stand upright, clockwise */ val degrees: Int = 0,
    val mirrored: Boolean = false, val part: Area = Area(0f, 0f, 1f, 1f), val light: Light = Light.PLAIN,
) {
    /** how the brightness is written: brighter-than-white video is brought down to the usual one */
    enum class Light { PLAIN, HLG, PQ }
    companion object { val IDENTITY = FloatArray(16) { if (it % 5 == 0) 1f else 0f } }
}

/** Draws the sprites of [ClipScene] with the graphics processor. Lives on the thread of its [Gl]. */
internal class ClipPainter(private val art: ClipArt) {
    private val plain = Program(PICTURE, "sampler2D", "")
    private val outside by lazy { Program(PICTURE, "samplerExternalOES", "#extension GL_OES_EGL_image_external : require\n") }
    private val line = Gl.program(VERTEX, LINE)
    private val back = Gl.texture(art.back.bitmap)
    private val body = Gl.texture(art.body.bitmap)
    private val front = Gl.texture(art.front.bitmap)
    private val wheel = Gl.texture(art.wheel.bitmap)
    private val lit = Gl.texture(art.lit.bitmap)
    private val cones = art.cones.map { Gl.texture(it.bitmap) }
    private val shade = lazy { Gl.texture(art.shade.bitmap) }
    /** only what is seen now: a song has a hundred lines */
    private val words = HashMap<SungLines.Card, Int>()
    private val corners = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)); position(0) }

    private class Program(text: String, sampler: String, head: String) {
        val id = Gl.program(VERTEX, head + "precision highp float;\nuniform $sampler pic;\n" + text)
        val place = GLES20.glGetUniformLocation(id, "place")
        val cut = GLES20.glGetUniformLocation(id, "cut")
        val light = GLES20.glGetUniformLocation(id, "light")
        val shown = GLES20.glGetUniformLocation(id, "shown")
    }

    /** The whole frame into the current surface, [width] by [height] points of it from [left], [bottom]. */
    fun draw(sprites: List<Sprite>, own: OwnPicture?, left: Int, bottom: Int, width: Int, height: Int) {
        GLES20.glViewport(left, bottom, width, height)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, corners)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        for (s in sprites) when (s) {
            is Sprite.Still -> { blend(s.what != Layer.BACK); picture(when (s.what) { Layer.BACK -> back; Layer.BODY -> body; Layer.FRONT -> front }, art.back.area) }
            is Sprite.Wheel -> { blend(true); picture(wheel, art.wheel.area, s.x, s.y, s.scale, s.degrees) }
            is Sprite.Cone -> { blend(true); picture(cones[s.index], art.cones[s.index].area, s.x, s.y, s.scale) }
            is Sprite.Lit -> {
                blend(true)
                val a = art.lit.area
                picture(lit, s.area, cut = Area((s.area.left - a.left) / a.width, (s.area.top - a.top) / a.height, (s.area.right - a.left) / a.width, (s.area.bottom - a.top) / a.height))
            }
            is Sprite.Stick -> { blend(true); stick(s) }
            is Sprite.Video -> { blend(false); own?.let { own(it, s.window) } }
            is Sprite.Shade -> { blend(true); picture(shade.value, s.area, shown = s.shown) }
            is Sprite.Words -> { blend(true); picture(words.getOrPut(s.card) { art.words(s.card).let { b -> Gl.texture(b).also { b.recycle() } } }, s.area, shown = s.shown) }
        }
        val gone = words.keys.filter { card -> sprites.none { it is Sprite.Words && it.card == card } }
        for (card in gone) words.remove(card)?.let { GLES20.glDeleteTextures(1, intArrayOf(it), 0) }
    }

    /** Only the picture of the window, over the whole surface: what is filmed is kept without the frame. */
    fun draw(own: OwnPicture, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, corners)
        blend(false)
        own(own, Area(0f, 0f, ClipScene.WIDTH, ClipScene.HEIGHT))
    }

    private fun blend(on: Boolean) = if (on) GLES20.glEnable(GLES20.GL_BLEND) else GLES20.glDisable(GLES20.GL_BLEND)

    private fun picture(texture: Int, area: Area, x: Float = 0f, y: Float = 0f, scale: Float = 1f, degrees: Float = 0f, cut: Area = Area(0f, 0f, 1f, 1f), shown: Float = 1f) {
        GLES20.glUseProgram(plain.id)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLES20.glUniformMatrix3fv(plain.place, 1, false, place(area, x, y, scale, degrees), 0)
        GLES20.glUniformMatrix3fv(plain.cut, 1, false, floatArrayOf(cut.width, 0f, 0f, 0f, cut.height, 0f, cut.left, cut.top, 1f), 0)
        GLES20.glUniform1i(plain.light, 0)
        GLES20.glUniform1f(plain.shown, shown)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun own(o: OwnPicture, window: Area) {
        val p = if (o.outside) outside else plain
        GLES20.glUseProgram(p.id)
        GLES20.glBindTexture(if (o.outside) Gl.OUTSIDE else GLES20.GL_TEXTURE_2D, o.texture)
        GLES20.glUniformMatrix3fv(p.place, 1, false, place(window), 0)
        GLES20.glUniformMatrix3fv(p.cut, 1, false, OwnCut.of(o.part, o.degrees, o.mirrored, o.matrix, o.outside), 0)
        GLES20.glUniform1i(p.light, o.light.ordinal)
        GLES20.glUniform1f(p.shown, 1f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun stick(s: Sprite.Stick) {
        val r = s.width / 2 + 0.2f
        val area = Area(minOf(s.x1, s.x2) - r, minOf(s.y1, s.y2) - r, max(s.x1, s.x2) + r, max(s.y1, s.y2) + r)
        GLES20.glUseProgram(line)
        GLES20.glUniformMatrix3fv(GLES20.glGetUniformLocation(line, "place"), 1, false, place(area), 0)
        GLES20.glUniformMatrix3fv(GLES20.glGetUniformLocation(line, "cut"), 1, false, floatArrayOf(area.width, 0f, 0f, 0f, area.height, 0f, area.left, area.top, 1f), 0)
        GLES20.glUniform4f(GLES20.glGetUniformLocation(line, "ends"), s.x1, s.y1, s.x2, s.y2)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(line, "wide"), s.width / 2)
        val c = art.stick
        GLES20.glUniform3f(GLES20.glGetUniformLocation(line, "color"), (c shr 16 and 0xFF) / 255f, (c shr 8 and 0xFF) / 255f, (c and 0xFF) / 255f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    /** From 0..1 of a picture to the frame: into its area, turned and scaled around the zero, moved, y down. */
    private fun place(a: Area, x: Float = 0f, y: Float = 0f, scale: Float = 1f, degrees: Float = 0f): FloatArray {
        val r = Math.toRadians(degrees.toDouble())
        val c = cos(r).toFloat() * scale
        val s = sin(r).toFloat() * scale
        val kx = 2 / ClipScene.WIDTH
        val ky = -2 / ClipScene.HEIGHT
        return floatArrayOf(
            c * a.width * kx, s * a.width * ky, 0f,
            -s * a.height * kx, c * a.height * ky, 0f,
            (c * a.left - s * a.top + x) * kx - 1, (s * a.left + c * a.top + y) * ky + 1, 1f,
        )
    }

    fun release() {
        val all = intArrayOf(back, body, front, wheel, lit) + cones + words.values + if (shade.isInitialized()) listOf(shade.value) else emptyList()
        GLES20.glDeleteTextures(all.size, all, 0)
    }

    private companion object {
        const val VERTEX = "attribute vec2 at; uniform mat3 place; uniform mat3 cut; varying vec2 uv;\n" +
            "void main() { gl_Position = vec4((place * vec3(at, 1.0)).xy, 0.0, 1.0); uv = (cut * vec3(at, 1.0)).xy; }"

        /** light 1: HLG, 2: PQ, both in the wide colours: to linear light, to the usual colours, softly down below the white */
        const val PICTURE = """
uniform int light;
uniform float shown;
varying vec2 uv;
vec3 hlg(vec3 e) {
    vec3 low = e * e / 3.0;
    vec3 high = (exp((e - 0.55991073) / 0.17883277) + 0.28466892) / 12.0;
    vec3 scene = mix(low, high, step(0.5, e));
    float y = dot(scene, vec3(0.2627, 0.6780, 0.0593));
    return scene * pow(max(y, 0.0001), 0.2) * 4.93;
}
vec3 pq(vec3 e) {
    vec3 p = pow(max(e, 0.0), vec3(1.0 / 78.84375));
    return pow(max(p - 0.8359375, 0.0) / (18.8515625 - 18.6875 * p), vec3(1.0 / 0.1593017578125)) * 49.26;
}
void main() {
    vec4 c = texture2D(pic, uv);
    if (light > 0) {
        vec3 l = light == 1 ? hlg(c.rgb) : pq(c.rgb);
        l = mat3(1.6605, -0.1246, -0.0182, -0.5876, 1.1329, -0.1006, -0.0728, -0.0083, 1.1187) * l;
        l = max(l, 0.0);
        float top = max(max(l.r, l.g), max(l.b, 0.0001));
        float down = top < 0.75 ? top : 0.75 + 0.25 * (1.0 - exp((0.75 - top) / 0.7));
        c = vec4(pow(l * down / top, vec3(1.0 / 2.2)), 1.0);
    }
    gl_FragColor = c * shown;
}"""

        const val LINE = """precision highp float;
uniform vec4 ends;
uniform float wide;
uniform vec3 color;
varying vec2 uv;
void main() {
    vec2 a = uv - ends.xy;
    vec2 b = ends.zw - ends.xy;
    float d = length(a - b * clamp(dot(a, b) / max(dot(b, b), 0.0001), 0.0, 1.0));
    float in_ = clamp((wide - d) * 10.0 + 0.5, 0.0, 1.0);
    gl_FragColor = vec4(color * in_, in_);
}"""
    }
}

/** Which point of the source is seen at a point of the window. */
internal object OwnCut {
    /**
     * 3 × 3, by columns, from 0..1 of the window (y down) to the texture. The window shows [part] of the upright
     * picture; [mirrored] as in a mirror; the source has to be turned by [degrees] to stand upright; [matrix]: what
     * the source itself says of its texture (y up).
     */
    fun of(part: Area, degrees: Int, mirrored: Boolean, matrix: FloatArray, outside: Boolean): FloatArray {
        fun at(x: Float, y: Float): Pair<Float, Float> {
            val ux = (part.left + x * part.width).let { if (mirrored) 1 - it else it }
            val uy = part.top + y * part.height
            val (sx, sy) = when (degrees.mod(360)) {
                90 -> uy to 1 - ux
                180 -> 1 - ux to 1 - uy
                270 -> 1 - uy to ux
                else -> ux to uy
            }
            if (!outside) return sx to sy
            val up = 1 - sy
            return matrix[0] * sx + matrix[4] * up + matrix[12] to matrix[1] * sx + matrix[5] * up + matrix[13]
        }
        val zero = at(0f, 0f)
        val right = at(1f, 0f)
        val down = at(0f, 1f)
        return floatArrayOf(right.first - zero.first, right.second - zero.second, 0f, down.first - zero.first, down.second - zero.second, 0f, zero.first, zero.second, 1f)
    }
}
