package app.smradio.ui

import android.graphics.RuntimeShader
import app.smradio.weather.Mist
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The shaders of the mist are understood by the graphics processor: a mistake in them throws here. What they draw is
 * not looked at: the graphics of Robolectric count long shaders differently from run to run.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class MistShaderTest {
    // Robolectric is a little older than AGSL: it reads a picture by another word
    private fun compiled(agsl: String) = RuntimeShader(agsl.replace("content.eval(at)", "sample(content, at)")).apply { setFloatUniform("size", 100f, 200f) }

    @Test fun `the light is a shader that takes the size of its pixel`() =
        compiled(Mist.lightShader(Mist.Spread(1f, 1f))).setFloatUniform("cell", 2f)

    @Test fun `the blur is a shader`() {
        compiled(Mist.blurShader(listOf(Mist.Spread(0.75f, 0.30f), Mist.Spread(3.2f, 0.48f))))
    }
}
