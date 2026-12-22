package app.smradio.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.smradio.weather.FrostStyle
import app.smradio.weather.Glass
import app.smradio.weather.Mist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The weather glass over the app: seen at once, marked by the finger, and never in the way of a touch. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h640dp-mdpi")
class GlassOverlayTest {
    @get:Rule val compose = createComposeRule()
    private var clicks = 0

    private fun show(glass: Glass, screen: Color = Color.Black, shoot: () -> Bitmap = { solid(screen) }) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val behind = remember { BehindGlass().apply { this.shoot = { shoot() } } }
            Box(Modifier.fillMaxSize().testTag("all")) {
                Box(Modifier.fillMaxSize().behindGlass(behind).background(screen)) {
                    Box(Modifier.align(Alignment.Center).size(120.dp).testTag("button").clickable { clicks++ })
                }
                GlassOverlay(glass, FrostStyle.AUTO, behind = behind)
            }
        }
        // the pictures are worked out on another thread; the mist comes slowly
        repeat(40) {
            run(Mist.GROW_MS / 30)
            // nothing is drawn here unless asked for, and the glass sees only what has been drawn
            if (it == 5) light()
            Thread.sleep(25)
        }
    }

    /** Robolectric takes no pictures of layers (they come out empty): the screen here is of one colour anyway */
    private fun solid(c: Color) = Bitmap.createBitmap(90, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(c.toArgb()) }

    private fun run(ms: Int) = repeat(ms / 16 + 1) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }

    /** how light the glass is around the middle of the screen, where the finger goes: green, or the channel at [shift] */
    private fun light(shift: Int = 8): Double {
        val b = compose.onNodeWithTag("all").captureToImage().asAndroidBitmap()
        var sum = 0L
        for (y in 314..326) for (x in 174..186) sum += b.getPixel(x, y) shr shift and 0xFF
        return sum / 169.0
    }

    @Test fun `the glass is seen without opening its mode`() {
        show(Glass(0f, 0.8f))
        assertTrue("${light()}", light() > 9)
    }

    @Test fun `over a black screen the mist is almost black`() {
        show(Glass(0f, 0.8f))
        assertTrue("${light()}", light() < 26)
    }

    @Test fun `the mist shines with what is behind it`() {
        show(Glass(0f, 0.8f), Color(0xFF004000))
        val added = light() - 64
        assertTrue("green $added, red ${light(16)}", added > light(16) + 6)
    }

    @Test fun `amber stays amber under the mist`() {
        show(Glass(0f, 0.8f), Color(0xFFFFB000))
        // the green part of it is 0.69 of the red one
        assertTrue("red ${light(16)}, green ${light()}", light() / light(16) < 0.82)
    }

    @Test fun `black on a bright tab stays readable - the mist adds less where it is bright`() {
        show(Glass(0f, 0.8f), Color(0xFFE0E0E0))
        assertTrue("${light()}", light() < 245)
    }

    @Test fun `after a failed picture of the screen another is taken`() {
        var tries = 0
        show(Glass(0f, 0.8f), Color(0xFF004000)) { if (tries++ == 0) error("no picture") else solid(Color(0xFF004000)) }
        run(35_000); Thread.sleep(200); run(2_000); Thread.sleep(200); run(2_000)
        assertTrue("tries $tries", tries > 1)
        assertTrue("green ${light() - 56}, red ${light(16)}", light() - 56 > light(16) + 6)
    }

    @Test fun `without a picture of the screen the mist is still there`() {
        show(Glass(0f, 0.8f), shoot = { error("no picture") })
        assertTrue("${light()}", light() in 9.0..26.0)
    }

    @Test fun `a touch goes to the button under the glass and wipes the mist`() {
        show(Glass(0f, 0.8f))
        val before = light()
        compose.onNodeWithTag("button").performTouchInput { down(Offset(60f, 60f)) }
        run(100)
        compose.onNodeWithTag("button").performTouchInput { up() }
        run(100)
        assertEquals(1, clicks)
        assertTrue("$before -> ${light()}", light() < before * 0.5)
    }

    @Test fun `a tap leaves the ice whole`() {
        show(Glass(1f, 0f))
        val before = light()
        assertTrue("there is ice: $before", before > 3)
        compose.onNodeWithTag("button").performTouchInput { down(Offset(60f, 60f)) }
        run(100)
        compose.onNodeWithTag("button").performTouchInput { up() }
        run(100)
        assertEquals(1, clicks)
        assertEquals(before, light(), before * 0.05)
    }
}
