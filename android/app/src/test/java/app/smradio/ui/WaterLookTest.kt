package app.smradio.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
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
    // Robolectric is a little older than AGSL: it reads a picture by another word
    private fun shader(agsl: String) = RuntimeShader(Regex("content\\.eval\\(").replace(agsl, "sample(content, "))

    private fun look(screen: (Canvas) -> Unit): Bitmap {
        val n = 100
        val pack = Bitmap.createBitmap(n, n * 2 + WaterLens.GAP, Bitmap.Config.ARGB_8888)
        val c = Canvas(pack)
        c.save(); c.clipRect(0, 0, n, n); screen(c); c.restore()
        val drop = shader(WaterLens.dropShader)
        drop.setFloatUniform("at", 50f, 50f); drop.setFloatUniform("r", 20f); drop.setFloatUniform("size", 10f / WaterLens.R_MAX)
        drop.setFloatUniform("way", 0f, 1f); drop.setFloatUniform("tall", 1f); drop.setFloatUniform("shape", 0f)
        c.translate(0f, (n + WaterLens.GAP).toFloat())
        c.drawRect(0f, 0f, n.toFloat(), n.toFloat(), Paint().apply { shader = drop; blendMode = BlendMode.PLUS })
        val lens = shader(WaterLens.lensShader)
        lens.setInputShader("content", BitmapShader(pack, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        lens.setFloatUniform("size", n.toFloat(), n.toFloat()); lens.setFloatUniform("px", 2f); lens.setFloatUniform("cell", 1f)
        val out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        Canvas(out).apply { screen(this); drawRect(0f, 0f, n.toFloat(), n.toFloat(), Paint().apply { shader = lens }) }
        return out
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

    @Test fun `a line under the drop is seen in it bigger`() {
        // 6 px wide in the middle
        val b = look { it.drawColor(Color.BLACK); it.drawRect(47f, 0f, 53f, 100f, Paint().apply { color = Color.WHITE }) }
        val inside = (30 until 70).count { b.light(it, 52) > 128 }
        val outside = (30 until 70).count { b.light(it, 5) > 128 }
        assertTrue("$outside -> $inside", inside in outside + 2..outside * 2)
    }
}
