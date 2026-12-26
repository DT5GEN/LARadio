package app.smradio.ui

import android.graphics.Bitmap
import android.os.BatteryManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import app.smradio.data.Genre
import app.smradio.ui.nav.BackStack
import app.smradio.ui.nav.Destination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** One clock over all the portrait screens: always at the same point, and nothing of a screen lies under it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-mdpi")
class ClockEverywhereTest {
    @get:Rule val compose = createComposeRule()

    private val middle = IntRect(183, 0, 201, 27)
    private var screen by mutableStateOf("home")

    @Before fun battery() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        shadowOf(context.getSystemService(BatteryManager::class.java)).setIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY, 87)
    }

    @Composable private fun Screen(name: String) = when (name) {
        "home" -> HomeHeader({}, {}, {})
        "genre" -> GenreScreen(Genre("country", "Country", "Кантри", 1), false, emptyList(), emptySet(), null, {}, { _, _ -> }, {}, {})
        "long" -> GenreScreen(Genre("oldies", "Oldies", "Хиты 70–90-х", 1), false, emptyList(), emptySet(), null, {}, { _, _ -> }, {}, {})
        else -> HeadedScreen("Эквалайзер", {}, end = { Box(Modifier.testTag("end")) { FilterChip("ВКЛ", true, Lit) {} } }) { Text("content") }
    }

    private fun show(fontScale: Float = 1f, cut: IntRect? = middle, style: SegmentStyle = SegmentStyle.OFF) = compose.setContent {
        CompositionLocalProvider(
            LocalDensity provides Density(LocalDensity.current.density, fontScale), LocalCameraRects provides listOfNotNull(cut), LocalSegments provides style,
        ) {
            Box(Modifier.fillMaxSize().background(Bg).testTag("all")) { WithClock(shown = true) { Screen(screen) } }
        }
    }

    private fun box(text: String): DpRect = compose.onNodeWithText(text, substring = true).getUnclippedBoundsInRoot()
    private val battery get() = clock
    private fun DpRect.meets(o: DpRect) = left < o.right && o.left < right && top < o.bottom && o.top < bottom
    private fun DpRect.meets(o: IntRect) = left.value < o.right && o.left < right.value && top.value < o.bottom && o.top < bottom.value

    private val clock get() = compose.onNodeWithTag("clock").getUnclippedBoundsInRoot()
    private fun picture(): Bitmap = compose.onNodeWithTag("all").captureToImage().asAndroidBitmap()

    private fun samePoint(style: SegmentStyle) {
        show(style = style)
        val at = battery
        val home = picture()
        for (s in listOf("genre", "long", "eq")) {
            compose.runOnIdle { screen = s }
            compose.waitForIdle()
            assertEquals("one clock on $s", 1, compose.onAllNodesWithText("87%", substring = true).fetchSemanticsNodes().size)
            assertEquals(s, at, battery)
            val now = picture()
            for (y in 0 until at.bottom.value.toInt()) for (x in 255 until 384) assertEquals("$s at $x, $y", home.getPixel(x, y), now.getPixel(x, y))
        }
    }

    @Test fun `the clock stands at the same pixels on every screen`() = samePoint(SegmentStyle.OFF)

    @Test fun `and with the segment digits`() = samePoint(SegmentStyle.entries.last())

    @Test fun `the clock is where it was on the home screen`() {
        show()
        assertEquals(4f, battery.top.value, 0.5f)
        assertEquals(384f - 16, battery.right.value, 0.5f)
        assertTrue("the tagline is level with it", level(box("LIVE")))
    }

    /** it ends in the box of the clock; the pixels are looked at in [TopLineTest] */
    private fun level(t: DpRect) = t.bottom <= clock.bottom + 1.dp && t.bottom > clock.top + (clock.bottom - clock.top) * 0.6f

    private fun tagline(fontScale: Float, cut: IntRect? = middle): DpRect {
        show(fontScale, cut)
        val t = box("АНДЖЕЛЕС")
        assertFalse("$t under the clock $clock", t.meets(clock))
        if (cut != null) assertFalse("$t under the camera $cut", t.meets(cut))
        assertTrue("one line: $t", t.height < 13.dp * fontScale * 1.6f)
        assertTrue("level with the clock", level(t))
        return t
    }

    @Test fun `the line of the home screen, big letters`() { tagline(1.3f); box("LIVE") }
    @Test fun `the line of the home screen, huge letters`() { tagline(2f) }
    @Test @Config(qualifiers = "ru-w320dp-h640dp-mdpi") fun `the line of the home screen, big letters, narrow`() { tagline(1.3f, IntRect(151, 0, 169, 27)) }

    private fun nothingUnder(cut: IntRect?, fontScale: Float) {
        show(fontScale, cut)
        for (s in listOf("genre", "long", "eq")) {
            compose.runOnIdle { screen = s }
            compose.waitForIdle()
            val title = box(mapOf("genre" to "Кантри", "long" to "Хиты", "eq" to "Эквалайзер").getValue(s))
            val back = box("НАЗАД")
            assertFalse("$s: $title under the clock $battery", title.meets(clock))
            assertFalse("$s: back $back", back.meets(clock))
            assertTrue("$s: back is easy to hit", back.height >= 48.dp)
            if (cut != null) for (b in listOf(title, back, clock)) assertFalse("$s: $b under the camera $cut", b.meets(cut))
            if (s == "eq") {
                val end = compose.onNodeWithTag("end").getUnclippedBoundsInRoot()
                assertTrue("the button $end under the clock $battery", end.top >= clock.bottom - 0.5.dp)
            }
        }
    }

    @Test fun `the camera in the middle`() = nothingUnder(middle, 1f)
    @Test fun `the camera in the middle, big letters`() = nothingUnder(middle, 1.3f)
    @Test fun `the camera in the left corner`() = nothingUnder(IntRect(14, 0, 40, 30), 1f)
    @Test fun `the camera in the right corner`() = nothingUnder(IntRect(340, 0, 366, 30), 1f)
    @Test fun `no camera`() = nothingUnder(null, 1f)
    @Test fun `no camera, big letters`() = nothingUnder(null, 1.3f)
    @Test @Config(qualifiers = "ru-w320dp-h640dp-mdpi") fun `a narrow screen`() = nothingUnder(IntRect(151, 0, 169, 27), 1f)
    @Test @Config(qualifiers = "ru-w320dp-h640dp-mdpi") fun `a narrow screen, big letters`() = nothingUnder(IntRect(151, 0, 169, 27), 1.3f)
    @Test @Config(qualifiers = "ru-w320dp-h640dp-mdpi") fun `a narrow screen without a camera, big letters`() = nothingUnder(null, 1.3f)

    @Test fun `the clock stands on every portrait screen, on the car one too - the side keeps its own`() {
        val home = BackStack()
        assertTrue(clockShown(landscape = false))
        assertFalse(clockShown(landscape = true))
        assertFalse("the home screen has its big name", brandShown(landscape = false, home))
        for (d in listOf(Destination.Settings, Destination.Genre("rock"), Destination.Guest("fr"), Destination.Forecast)) assertTrue("$d", brandShown(landscape = false, home.open(d)))
        for (s in listOf(home.openCar(), home.openCar().showCarText(true), home.openCar().open(Destination.CarRecordings))) assertTrue("$s", brandShown(landscape = false, s))
        for (d in listOf(Destination.Lyrics, Destination.LyricsReader)) assertFalse("the text page keeps its lines", brandShown(landscape = false, home.open(d)))
        assertFalse(brandShown(landscape = true, home.open(Destination.Settings)))
    }

    @Test fun `a screen without an address begins under the line too when the name stands there`() {
        compose.setContent {
            CompositionLocalProvider(LocalCameraRects provides listOf(middle), LocalPhoneState provides PhoneState(87)) {
                WithClock(shown = true, brand = true) { HeadedScreen("Записи", {}) { Text("content") } }
            }
        }
        assertTrue(box("НАЗАД").top >= clock.bottom - 0.5.dp)
        assertFalse(box("Записи").meets(middle))
        assertTrue("right under it", box("НАЗАД").top < clock.bottom + 4.dp)
    }

    private fun car(cut: IntRect?, text: Boolean) {
        compose.setContent {
            CompositionLocalProvider(LocalCameraRects provides listOfNotNull(cut), LocalPhoneState provides PhoneState(87, net = Net.WIFI, gps = true)) {
                WithClock(shown = true, brand = true, pressed = false) {
                    CarScreen(
                        app.smradio.data.Catalog(genres = listOf(Genre("g", "Pop", "Поп", 1))), emptySet(), PlayerUi(), emptyList(), "la", {}, { _, _ -> }, {}, null, {}, {}, {}, false, app.smradio.playback.rec.RecState(), {}, {},
                        lyrics = CarLyrics(LyricsState(), 0, { null }, { false }, {}, {}), textOpen = text,
                    )
                }
            }
        }
        val exit = box("ВЫХОД")
        assertFalse("$exit under the clock $clock", exit.meets(clock))
        // the letters, not only the frame of the button
        assertTrue("right under it: $exit", exit.top.value in 14f..32f)
        compose.onNodeWithTag("clock-press").assertDoesNotExist()
        compose.onNodeWithTag("brand-press").assertDoesNotExist()
        compose.onNodeWithTag("brand").assertExists()
    }

    @Test fun `the car has the line over its buttons`() = car(null, text = false)
    @Test fun `and with the lyrics`() = car(middle, text = true)
}
