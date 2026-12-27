package app.smradio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSensor
import org.robolectric.util.ReflectionHelpers
import java.util.Random

/** Rain and snow in the app: they begin and end with the weather, the finger wipes them and still presses the buttons. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w360dp-h640dp-mdpi")
class RainOnGlassTest {
    @get:Rule val compose = createComposeRule()

    private fun pass(ms: Long) { compose.mainClock.advanceTimeBy(ms); compose.waitForIdle() }

    @Test fun `it rains only while the weather says so, and only on screen`() {
        val keeper = GlassKeeper { Random(1) }
        val glass = mutableStateOf(Glass(0f, 0f))
        val visible = MutableStateFlow(true)
        compose.mainClock.autoAdvance = false
        compose.setContent { CompositionLocalProvider(LocalOnScreen provides visible) { GlassOverlay(glass.value, FrostStyle.AUTO, keeper = keeper) } }
        pass(500)
        val live = keeper.liveOf(GlassTurn.of(0, 360f, 640f))
        repeat(20) { pass(200) }
        assertTrue("dry", live.drops.empty)
        assertEquals("no frames", 0, live.runTick + live.stillTick)
        glass.value = Glass(0f, 0f, Fall(1f, 0f))
        repeat(50) { pass(100) }
        assertTrue("${live.drops.drops.size}", live.drops.drops.size > 5)
        visible.value = false
        repeat(5) { pass(100) }
        val frames = live.runTick + live.stillTick
        repeat(20) { pass(200) }
        assertEquals("in the background nothing is drawn", frames, live.runTick + live.stillTick)
    }

    @Test fun `a finger wipes the drops and the button under them is pressed`() {
        val keeper = GlassKeeper { Random(1) }
        var pressed = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Box(Modifier.fillMaxSize().testTag("all")) {
                Box(Modifier.fillMaxSize().clickable { pressed++ })
                GlassOverlay(Glass(0f, 0f, Fall(0.01f, 0f)), FrostStyle.AUTO, keeper = keeper)
            }
        }
        pass(500)
        val drops = keeper.liveOf(GlassTurn.of(0, 360f, 640f)).drops
        val under = LiveDrops.Drop(100f, 200f, 2f)
        val aside = LiveDrops.Drop(300f, 500f, 2f)
        drops.put(under); drops.put(aside)
        compose.onNodeWithTag("all").performTouchInput { down(Offset(100f, 200f)); up() }
        pass(300)
        assertTrue(under !in drops.drops)
        assertTrue(aside in drops.drops)
        assertEquals(1, pressed)
    }

    @Test fun `a flake is white lines, less of them the more it has melted`() {
        val pictures = IcePictures(3f)
        assertEquals("not on the main thread", null, pictures.sheet(0))
        pictures.prepare()
        fun ink(p: Int, melt: Float): Int {
            val b = pictures.sheet(p)!!.asAndroidBitmap()
            val at = pictures.place((melt * IcePictures.STAGES).toInt(), lost = false)
            return (0 until pictures.cell).sumOf { x -> (0 until pictures.cell).count { y -> b.getPixel(at.x + x, at.y + y) ushr 24 > 60 } }
        }
        for (p in 0 until SnowCrystal.PATTERNS) {
            val all = listOf(0f, 0.3f, 0.6f, 0.9f).map { ink(p, it) }
            // at first the lines swell a little while they get shorter
            assertTrue("$p: $all", all[1] < all[0] * 1.1)
            all.drop(1).zipWithNext { a, b -> assertTrue("$p: $all", b < a) }
        }
        val once = pictures.sheet(1)
        pictures.prepare()
        assertTrue("made once", pictures.sheet(1) === once)
    }

    /** the biggest flake, drawn as it melts: what changes from one look to the next, a tenth of a second later */
    @Test fun `a big flake melts without steps`() {
        val pictures = IcePictures(2f).apply { prepare() }
        val side = 76
        fun look(melt: Float): IntArray {
            val b = ImageBitmap(side, side)
            CanvasDrawScope().draw(Density(2f), LayoutDirection.Ltr, Canvas(b), Size(side.toFloat(), side.toFloat())) {
                translate(side / 2f, side / 2f) { drawIce(pictures, 3, melt, 14f * 2 * 2 * IcePictures.ROOM, 0.92f) }
            }
            return IntArray(side * side).also { b.readPixels(it) }
        }
        var last = look(0f)
        // of each look, how much it differs from the last one: all together, and the pixel that differs most
        val changes = (1..100).map { i ->
            val now = look(i / 100f)
            val by = now.indices.map { kotlin.math.abs((now[it] ushr 24) - (last[it] ushr 24)) }
            last = now
            by.sum() to by.max()
        }
        assertTrue("it always melts: $changes", changes.take(90).all { it.first > 0 })
        assertTrue("no pixel leaps, a third of the light at most: $changes", changes.all { it.second < 85 })
        assertTrue("whole it is white", look(0f).any { it ushr 24 > 230 })
    }

    /** how much is left of a mist at the middle of a drop and beside it */
    private fun mistIn(look: DropLook): Pair<Int, Int> {
        val b = ImageBitmap(60, 60)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(b), Size(60f, 60f)) {
            drawRect(androidx.compose.ui.graphics.Color.White)
            drawDrop(GlassTurn.of(0, 60f, 60f), LiveDrops.Drop(30f, 30f, 12f), look)
        }
        return b.asAndroidBitmap().let { (it.getPixel(30, 30) ushr 24) to (it.getPixel(3, 30) ushr 24) }
    }

    @Test fun `before Android 13 a drop in a mist is not a black hole - no lens fills it with light`() {
        val (inside, beside) = mistIn(mistLook(lens = false))
        assertEquals(255, beside)
        assertTrue("$inside", inside in 150..230)
        assertEquals("the lens has the mist in it", 0, mistIn(mistLook(lens = true)).first)
    }

    @Test fun `with the animations of the system off nothing falls and the sensor is not asked`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val manager = context.getSystemService(android.hardware.SensorManager::class.java)
        shadowOf(manager).addSensor(ShadowSensor.newInstance(android.hardware.Sensor.TYPE_GRAVITY))
        fun scale(x: Float) = ReflectionHelpers.callStaticMethod<Unit>(android.animation.ValueAnimator::class.java, "setDurationScale", ReflectionHelpers.ClassParameter.from(Float::class.java, x))
        scale(0f)
        try {
            val keeper = GlassKeeper { Random(1) }
            compose.mainClock.autoAdvance = false
            compose.setContent { GlassOverlay(Glass(0.4f, 0f, Fall(1f, 1f)), FrostStyle.AUTO, keeper = keeper) }
            pass(500)
            repeat(50) { pass(200) }
            val drops = keeper.liveOf(GlassTurn.of(0, 360f, 640f)).drops
            assertTrue(drops.empty && drops.flakes.isEmpty())
            assertEquals(0, shadowOf(manager).listeners.size)
        } finally { scale(1f) }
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
