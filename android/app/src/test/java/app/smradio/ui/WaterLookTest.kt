package app.smradio.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.HardwareBuffer
import android.media.ImageReader
import app.smradio.weather.WaterLens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What a drop looks like over a screen: clear water, not a black pearl. One drop of 20 px in the middle of 100×100. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class WaterLookTest {
    /**
     * Robolectric is a little older than AGSL: it reads a picture by another word. And it loses the uniforms on their way
     * to the shader, so here they are written into it.
     */
    private fun shader(agsl: String, vararg uniforms: Pair<String, String>): RuntimeShader {
        var text = agsl.replace("content.eval(", "sample(content, ")
        for ((name, value) in uniforms) {
            val before = text
            text = Regex("uniform (\\w+) $name;").replace(text) { "const ${it.groupValues[1]} $name = ${it.groupValues[1]}($value);" }
            check(text != before) { name }
        }
        return RuntimeShader(text)
    }

    /** Shaders are only drawn by the graphics processor, or what stands for it here. */
    private fun drawn(w: Int, h: Int, draw: (Canvas) -> Unit): Bitmap {
        val node = RenderNode("look").apply { setPosition(0, 0, w, h) }
        draw(node.beginRecording(w, h)); node.endRecording()
        val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 1, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
        val renderer = HardwareRenderer().apply { setSurface(reader.surface); setContentRoot(node); isOpaque = false }
        renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
        return reader.acquireNextImage().use { image ->
            val plane = image.planes[0]
            Bitmap.createBitmap(plane.rowStride / plane.pixelStride, h, Bitmap.Config.ARGB_8888).also { it.copyPixelsFromBuffer(plane.buffer) }
        }.also { renderer.destroy(); reader.close() }
    }

    private fun look(haze: Float = 0f, screen: (Canvas) -> Unit): Bitmap {
        val n = 100
        val pack = drawn(n, n * 2 + WaterLens.GAP) { c ->
            c.save(); c.clipRect(0, 0, n, n); screen(c); c.restore()
            val drop = shader(WaterLens.dropShader, "at" to "50.0, 50.0", "r" to "20.0", "size" to "${10f / WaterLens.R_MAX}", "way" to "0.0, 1.0", "tall" to "1.0", "shape" to "0.0")
            c.translate(0f, (n + WaterLens.GAP).toFloat())
            c.drawRect(0f, 0f, n.toFloat(), n.toFloat(), Paint().apply { shader = drop; blendMode = BlendMode.PLUS })
        }
        val lens = shader(WaterLens.lensShader, "size" to "$n.0, $n.0", "px" to "2.0", "cell" to "1.0", "haze" to "$haze")
        lens.setInputShader("content", BitmapShader(pack, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        return drawn(n, n) { screen(it); it.drawRect(0f, 0f, n.toFloat(), n.toFloat(), Paint().apply { shader = lens }) }
    }

    private fun Bitmap.light(x: Int, y: Int): Int { val p = getPixel(x, y); return maxOf(Color.red(p), Color.green(p), Color.blue(p)) }

    @Test fun `over a green button the drop is green and not darker`() {
        val b = look { it.drawColor(Color.rgb(0, 180, 60)) }
        for ((x, y) in listOf(50 to 50, 58 to 50, 50 to 58, 44 to 54)) {
            val p = b.getPixel(x, y)
            assertTrue("$x $y: ${Color.green(p)}", Color.green(p) >= 175)
            assertTrue("green, not grey", Color.green(p) > Color.red(p) * 2)
        }
        assertEquals("beside it the screen is as it was", Color.rgb(0, 180, 60), b.getPixel(5, 50))
    }

    @Test fun `over black only the crescent below and the glint above are seen`() {
        val b = look { it.drawColor(Color.BLACK) }
        assertTrue("the middle ${b.light(51, 52)}", b.light(51, 52) < 25)
        val crescent = (0 until 100).maxOf { d -> b.light((50 + d * 0.2f * 0.5f).toInt().coerceAtMost(99), (50 + d * 0.2f * 0.86f).toInt().coerceAtMost(99)) }
        assertTrue("the crescent $crescent", crescent > 50)
        val glint = (34..48).maxOf { x -> (34..48).maxOf { y -> b.light(x, y) } }
        assertTrue("the glint $glint", glint > 120)
        assertEquals("beside it nothing", 0, b.light(5, 50))
    }

    @Test fun `in a mist it is not a black hole`() {
        val b = look(haze = 1f) { it.drawColor(Color.BLACK) }
        assertTrue("${b.light(51, 52)}", b.light(51, 52) in 14..40)
    }

    @Test fun `a line under the drop is seen in it bigger`() {
        // 6 px wide in the middle
        val b = look { it.drawColor(Color.BLACK); it.drawRect(47f, 0f, 53f, 100f, Paint().apply { color = Color.WHITE }) }
        val inside = (30 until 70).count { b.light(it, 52) > 128 }
        val outside = (30 until 70).count { b.light(it, 5) > 128 }
        assertTrue("$outside -> $inside", inside in outside + 2..outside * 2)
    }
}
