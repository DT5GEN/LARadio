package app.smradio.ui

import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import app.smradio.weather.City
import app.smradio.weather.Fall
import app.smradio.weather.FrostStyle
import app.smradio.weather.Glass
import app.smradio.weather.GlassTurn
import app.smradio.weather.LiveDrops
import app.smradio.weather.SharedWeatherPrefs
import app.smradio.weather.SnowCrystal
import app.smradio.weather.TestFall
import app.smradio.weather.TestWeather
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Rain and snow in the app: they begin and end with the weather, the finger wipes them and still presses the buttons. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h640dp-mdpi")
class RainOnGlassTest {
    @get:Rule val compose = createComposeRule()

    private fun wait(ms: Long) { compose.mainClock.advanceTimeBy(ms); compose.waitForIdle() }

    @Test fun `it rains only while the weather says so, and only on screen`() {
        val keeper = GlassKeeper()
        val glass = mutableStateOf(Glass(0f, 0f))
        val visible = MutableStateFlow(true)
        compose.mainClock.autoAdvance = false
        compose.setContent { CompositionLocalProvider(LocalOnScreen provides visible) { GlassOverlay(glass.value, FrostStyle.AUTO, keeper = keeper) } }
        wait(500)
        val live = keeper.liveOf(GlassTurn.of(0, 360f, 640f))
        repeat(20) { wait(200) }
        assertTrue("dry", live.drops.empty)
        assertEquals("no frames", 0, live.runTick + live.stillTick)
        glass.value = Glass(0f, 0f, Fall(1f, 0f))
        repeat(50) { wait(100) }
        assertTrue("${live.drops.drops.size}", live.drops.drops.size > 5)
        visible.value = false
        repeat(5) { wait(100) }
        val frames = live.runTick + live.stillTick
        repeat(20) { wait(200) }
        assertEquals("in the background nothing is drawn", frames, live.runTick + live.stillTick)
    }

    @Test fun `a finger wipes the drops and the button under them is pressed`() {
        val keeper = GlassKeeper()
        var pressed = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Box(Modifier.fillMaxSize().testTag("all")) {
                Box(Modifier.fillMaxSize().clickable { pressed++ })
                GlassOverlay(Glass(0f, 0f, Fall(0.01f, 0f)), FrostStyle.AUTO, keeper = keeper)
            }
        }
        wait(500)
        val drops = keeper.liveOf(GlassTurn.of(0, 360f, 640f)).drops
        val under = LiveDrops.Drop(100f, 200f, 2f)
        val aside = LiveDrops.Drop(300f, 500f, 2f)
        drops.put(under); drops.put(aside)
        compose.onNodeWithTag("all").performTouchInput { down(Offset(100f, 200f)); up() }
        wait(300)
        assertTrue(under !in drops.drops)
        assertTrue(aside in drops.drops)
        assertEquals(1, pressed)
    }

    @Test fun `a flake is white lines, less of them the more it has melted`() {
        val pictures = IcePictures(3f)
        fun ink(b: Bitmap) = (0 until b.width).sumOf { x -> (0 until b.height).count { y -> b.getPixel(x, y) ushr 24 > 60 } }
        for (p in 0 until SnowCrystal.PATTERNS) {
            val all = listOf(0f, 0.3f, 0.6f, 0.9f).map { ink(pictures.of(p, it).asAndroidBitmap()) }
            all.zipWithNext { a, b -> assertTrue("$p: $all", b < a) }
        }
        assertTrue("made once", pictures.of(1, 0.31f) === pictures.of(1, 0.32f))
    }

    @Test fun `the test weather keeps what falls and tells it to the corner`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        for (f in TestFall.entries) {
            SharedWeatherPrefs(context).test = TestWeather(-3.0, 60, false, f)
            assertEquals(f, SharedWeatherPrefs(context).test?.fall)
        }
        context.getSharedPreferences("weather", 0).edit().putString("testFall", "HAIL").commit()
        assertEquals(TestFall.NONE, SharedWeatherPrefs(context).test?.fall)
        fun ui(t: TestWeather) = WeatherUi(true, City("Kyiv", "UA", 50.0, 30.0), 30, test = t)
        assertEquals(63, ui(TestWeather(-3.0, 60, true, TestFall.RAIN)).shown?.code)
        assertEquals(45, ui(TestWeather(5.0, 60, true)).shown?.code)
    }

    @Test fun `on the test screen rain of three kinds, snow and sleet can be chosen`() {
        val set = mutableListOf<TestWeather?>()
        compose.setContent { WeatherTestScreen(WeatherUi(true, City("Kyiv", "UA", 50.0, 30.0), 30, test = TestWeather(1.0, 60, false)), { set += it }, {}, {}) }
        for (name in listOf("МОРОСЬ", "ДОЖДЬ", "ЛИВЕНЬ", "СНЕГ", "МОКРЫЙ СНЕГ", "НЕТ")) compose.onNodeWithText(name).performScrollTo().performClick()
        assertEquals(listOf(TestFall.DRIZZLE, TestFall.RAIN, TestFall.STORM, TestFall.SNOW, TestFall.SLEET, TestFall.NONE), set.map { it?.fall })
    }
}
