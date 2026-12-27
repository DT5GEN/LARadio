package app.smradio.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.smradio.R
import app.smradio.weather.BreathListener
import app.smradio.weather.FrostStyle
import app.smradio.weather.Glass
import app.smradio.weather.Mist
import java.util.Random
import kotlin.math.pow
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The weather glass over the app: seen at once, marked by the finger, and never in the way of a touch. Robolectric
 * cannot put a shader on a layer, so the mist here is that of Android 12; the shader has a test of its own.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w360dp-h640dp-mdpi")
class GlassOverlayTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private var clicks = 0
    /** the drops of a mist come where chance puts them, and one in the middle is what [light] would measure */
    private val keeper = GlassKeeper { Random(1) }
    private var breath: BreathListener? = null

    private fun show(glass: Glass, screen: Color = Color.Black, optics: MistOptics = MistOptics.MATRIX) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val behind = remember { BehindGlass(optics) }
            Box(Modifier.fillMaxSize().testTag("all")) {
                Box(Modifier.fillMaxSize().behindGlass(behind).background(screen)) {
                    Box(Modifier.align(Alignment.Center).size(120.dp).testTag("button").clickable { clicks++ })
                }
                GlassOverlay(glass, FrostStyle.AUTO, wiping = breath != null, breathListener = breath, behind = behind, keeper = keeper)
            }
        }
        // the pictures are worked out on another thread; the mist comes slowly
        repeat(40) {
            run(Mist.GROW_MS / 30)
            // nothing is drawn here unless asked for, and the glass sees only what has been drawn
            if (it in 5..7) light()
            Thread.sleep(25)
        }
    }

    private fun run(ms: Int) = repeat(ms / 16 + 1) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }

    /** The screen as a phone draws it: before each frame the views are told of it; a picture taken here is not a frame. */
    private fun picture(): Bitmap {
        compose.runOnUiThread { compose.activity.window.decorView.viewTreeObserver.dispatchOnPreDraw() }
        return compose.onNodeWithTag("all").captureToImage().asAndroidBitmap()
    }

    /** how light the glass is around the middle of the screen, where the finger goes: green, or the channel at [shift] */
    private fun light(shift: Int = 8): Double {
        val b = picture()
        var sum = 0L
        for (y in 314..326) for (x in 174..186) sum += b.getPixel(x, y) shr shift and 0xFF
        return sum / 169.0
    }

    @Test fun `the glass is seen without opening its mode`() {
        show(Glass(0f, 0.8f))
        assertTrue("${light()}", light() > 9)
    }

    @Test fun `switched off it does not look at the screen, switched on it is seen at once`() {
        val fog = WeatherUi(true, app.smradio.weather.City("Kyiv", "UA", 50.0, 30.0), 30, glass = Glass(0f, 0.8f), glassOn = true, glassFull = true)
        var ui by mutableStateOf(fog.copy(glassOn = false))
        val behind = BehindGlass(MistOptics.MATRIX)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Box(Modifier.fillMaxSize().testTag("all")) {
                Box(Modifier.fillMaxSize().behindGlass(behind).background(Color(0xFF004000)))
                WeatherGlass(ui, onWipeDone = {}, breathListener = null, behind = behind, keeper = keeper)
            }
        }
        fun wait() = repeat(12) { run(500); light() }
        wait()
        assertEquals(false, behind.watched)
        assertEquals(64.0, light(), 0.5)
        ui = fog
        wait()
        assertEquals(true, behind.watched)
        assertTrue("${light()}", light() > 64 + 6)
        ui = fog.copy(glassOn = false)
        run(100)
        assertEquals("gone at once", 64.0, light(), 0.5)
        assertEquals(false, behind.watched)
    }

    @Test fun `the light glass leaves the middle as it is and only touches the edges`() {
        val behind = BehindGlass(MistOptics.MATRIX)
        val ui = WeatherUi(true, app.smradio.weather.City("Kyiv", "UA", 50.0, 30.0), 30, glass = Glass(0f, 0.8f), glassOn = true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Box(Modifier.fillMaxSize().testTag("all")) {
                Box(Modifier.fillMaxSize().behindGlass(behind).background(Color.Black).testTag("under").clickable { clicks++ })
                WeatherGlass(ui, onWipeDone = {}, breathListener = null, behind = behind, keeper = keeper)
            }
        }
        repeat(20) { run(500); Thread.sleep(20) }
        val b = picture()
        fun green(x: Int, y: Int) = b.getPixel(x, y) shr 8 and 0xFF
        assertEquals("the middle", 0, green(180, 320))
        assertEquals("the middle", 0, green(60, 320))
        for ((x, y) in listOf(1 to 320, 358 to 320, 180 to 1, 180 to 638)) assertTrue("$x $y ${green(x, y)}", green(x, y) in 20..60)
        assertEquals("the screen is not copied for it", false, behind.watched)
        compose.onNodeWithTag("under").performClick()
        assertEquals(1, clicks)
    }

    private fun falling(fall: app.smradio.weather.Fall) {
        val ui = WeatherUi(true, app.smradio.weather.City("Kyiv", "UA", 50.0, 30.0), 30, glass = Glass(0f, 0f, fall), glassOn = true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Box(Modifier.fillMaxSize().background(Color.Black).testTag("all")) { WeatherGlass(ui, onWipeDone = {}, breathListener = null, behind = BehindGlass(MistOptics.MATRIX)) }
        }
        var most = 0
        repeat(12) {
            run(500)
            Thread.sleep(60)
            val b = picture()
            var lit = 0
            for (y in 0 until b.height step 2) for (x in 0 until b.width step 2) if (b.getPixel(x, y) shr 8 and 0xFF > 25) lit++
            most = maxOf(most, lit)
        }
        assertTrue("$most", most in 3..600)
    }

    @Test fun `flakes are seen falling past the light glass`() = falling(app.smradio.weather.Fall(0f, 1f))

    @Test fun `drops are seen falling past the light glass`() = falling(app.smradio.weather.Fall(1f, 0f))

    @Test fun `the light goes with the screen and leaves no stain`() {
        var top by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val behind = remember { BehindGlass(MistOptics.MATRIX) }
            Box(Modifier.fillMaxSize().testTag("all")) {
                Box(Modifier.fillMaxSize().behindGlass(behind).background(Color.Black)) {
                    // moved as a list moves its rows: the row itself is not drawn anew
                    Box(Modifier.graphicsLayer { translationY = if (top) -200f else 0f }.align(Alignment.Center).size(160.dp, 40.dp).background(Color(0xFF00FF00)))
                }
                GlassOverlay(Glass(0f, 0.8f), FrostStyle.AUTO, behind = behind, keeper = keeper)
            }
        }
        /** one frame; the green beside the button and where the button may go: only the mist shines there */
        fun frame(): Pair<Double, Double> {
            val b = picture()
            fun green(y: Int): Double {
                var sum = 0L
                for (py in y - 6..y + 6) for (px in 264..276) sum += b.getPixel(px, py) shr 8 and 0xFF
                return sum / 169.0
            }
            return green(320) to green(120)
        }
        repeat(40) { run(Mist.GROW_MS / 30); if (it in 5..7 || it > 37) frame() }
        val (here, there) = frame()
        assertTrue("$here, $there", here > there + 5)
        for (up in listOf(true, false, true)) {
            top = up
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            // a picture taken here still has the light of the one before it; on a phone they are of one frame (D-194)
            frame()
            val (middle, above) = frame()
            val (lit, dark) = if (up) above to middle else middle to above
            assertEquals("lit where the button is, up $up", here, lit, 2.5)
            assertEquals("no stain where it was, up $up", there, dark, 2.5)
        }
    }

    @Test fun `over a black screen the mist is almost black`() {
        show(Glass(0f, 0.8f))
        assertTrue("${light()}", light() < 26)
    }

    @Test fun `the mist shines with what is behind it`() {
        show(Glass(0f, 0.8f), Color(0xFF004000))
        // the mist takes 12 % of the screen away before it adds its own
        val added = light() - 56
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

    @Test fun `the way to light the mist depends on the Android`() {
        assertEquals(listOf(MistOptics.ROOM, MistOptics.ROOM, MistOptics.MATRIX, MistOptics.MATRIX, MistOptics.SHADER), listOf(26, 30, 31, 32, 33).map(MistOptics::of))
    }

    @Test fun `an old Android cannot blur - the mist is lit by the room only`() {
        show(Glass(0f, 0.8f), Color(0xFF004000), MistOptics.ROOM)
        val added = light() - 56
        assertTrue("$added, red ${light(16)}", light(16) > 6 && kotlin.math.abs(added - light(16)) < 5)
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

    @Test fun `a breath is a mist of the colour of the screen, at the bottom only`() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        breath = BreathListener { _, heard -> repeat(200) { heard(true); delay(16) } }
        show(Glass.CLEAR, Color(0xFF004000))
        compose.onNodeWithText(app.getString(R.string.weather_breath)).performClick()
        repeat(30) { run(100); if (it % 10 >= 5) light(); Thread.sleep(25) }
        repeat(3) { run(16); light() }
        val b = picture()
        var red = 0; var green = 0
        for (x in 170 until 190) for (y in 600 until 620) { red += b.getPixel(x, y) shr 16 and 0xFF; green += b.getPixel(x, y) shr 8 and 0xFF }
        val r = red / 400.0
        // the seven blobs of a breath lie over each other here, and each takes a part of the screen away
        val g = green / 400.0 - 64 * (1.0 - Mist.DIM / 2).pow(7)
        assertTrue("green $g, red $r", r > 3 && g > r * 1.5)
        assertEquals("the middle is clear", 64.0, light(), 1.0)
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

    @Test fun `without a shader a drop is clear water too, not a black pearl`() {
        compose.setContent {
            Box(Modifier.fillMaxSize().testTag("all").background(Color(0xFF00A040))) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }) {
                    drawDrop(app.smradio.weather.GlassTurn.of(0, 360f, 640f), app.smradio.weather.LiveDrops.Drop(180f, 320f, 14f), DropLook.WATER)
                }
            }
        }
        val b = compose.onNodeWithTag("all").captureToImage().asAndroidBitmap()
        fun green(x: Int, y: Int) = b.getPixel(x, y) shr 8 and 0xFF
        assertEquals("the middle", 160, green(180, 320))
        assertTrue("the crescent ${green(186, 331)}", green(186, 331) > 175)
        assertTrue("the glint ${green(175, 314)}", green(175, 314) > 175)
        assertTrue("the darkest is still green", (160..200).minOf { x -> (300..345).minOf { y -> green(x, y) } } > 130)
    }
}
