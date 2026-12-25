package app.smradio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Region
import app.smradio.data.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The line over a genre: the radio, the country, the genre; the country is changed right in it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w384dp-h832dp-mdpi")
class AddressLineTest {
    @get:Rule val compose = createComposeRule()

    private val rock = Genre("rock", "Rock", "Рок", 1)
    private val catalog = Catalog(
        regions = listOf(Region("la", "Los Angeles", "Лос-Анджелес")), genres = listOf(rock, Genre("jazz", "Jazz", "Джаз", 2)),
        stations = listOf(
            Station("nashe", "Наше Радио", region = "ru", genres = listOf("rock")), Station("kroq", "KROQ", region = "la", genres = listOf("rock")),
            Station("fip", "FIP", region = "fr", genres = listOf("jazz")),
        ),
    )
    private var mine by mutableStateOf(listOf("ru", "la", "es"))
    private var guest by mutableStateOf<String?>(null)
    private val said = mutableListOf<String>()

    @Composable private fun Genre(landscape: Boolean = false) {
        val region = RegionView.of(catalog, mine, "ru", guest)
        val path = rememberCountryPath(catalog, region, "rock", onHome = { said += "home" }, onCountry = { said += it }, onAdd = { id, instead -> said += "add $id for $instead" })
        CompositionLocalProvider(LocalScreenPath provides path) {
            GenreScreen(rock, landscape, region.stations, emptySet(), null, {}, { _, _ -> }, {}, {})
        }
    }

    private fun show(fontScale: Float = 1f, landscape: Boolean = false) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale), LocalCameraRects provides listOf(IntRect(183, 0, 201, 27)), LocalPhoneState provides PhoneState(87, net = Net.WIFI, gps = true)) {
            Box(Modifier.fillMaxSize()) { if (landscape) Genre(true) else WithClock(shown = true) { Genre() } }
        }
    }

    private fun box(text: String) = compose.onNodeWithText(text).getUnclippedBoundsInRoot()
    private fun radio() = compose.onNodeWithContentDescription("На главный экран")
    private fun country(say: String = "Страна: Россия, сменить") = compose.onNodeWithContentDescription(say)
    private fun press(text: String) { compose.onNodeWithText(text, substring = true).performClick(); compose.waitForIdle() }

    @Test fun `the radio, the country and the genre stand in one line under the clock, and the title is not doubled`() {
        show()
        val line = listOf(radio().getUnclippedBoundsInRoot(), country().getUnclippedBoundsInRoot(), box("Рок"))
        for ((a, b) in line.zipWithNext()) {
            assertTrue("$a then $b", a.right <= b.left)
            assertEquals("one line", ((a.top + a.bottom) / 2).value, ((b.top + b.bottom) / 2).value, 1.5f)
        }
        for (b in line.take(2)) assertTrue("easy to hit: ${b.height}", b.height >= 48.dp)
        assertTrue(box("Рок").top >= compose.onNodeWithTag("clock").getUnclippedBoundsInRoot().bottom)
        compose.onNodeWithText("Rock").assertDoesNotExist()
        compose.onNodeWithText("НАЗАД", substring = true).assertDoesNotExist()
        radio().performClick()
        assertEquals(listOf("home"), said)
    }

    @Test fun `the press opens the list, and another country is chosen in it`() {
        show()
        country().performClick()
        compose.waitForIdle()
        for (t in listOf("Россия · рок", "Лос-Анджелес · рок", "Испания", "ДРУГАЯ СТРАНА…")) compose.onNodeWithText(t).assertIsDisplayed()
        assertTrue("${box("Россия · рок")} over ${box("Лос-Анджелес · рок")}", box("Лос-Анджелес · рок").top >= box("Россия · рок").bottom)
        press("Лос-Анджелес")
        assertEquals(listOf("la"), said)
        compose.onNodeWithText("ДРУГАЯ СТРАНА…").assertDoesNotExist()
    }

    @Test fun `holding the country does the same`() {
        show()
        country().performTouchInput { longClick(durationMillis = 1_300) }
        compose.waitForIdle()
        compose.onNodeWithText("ДРУГАЯ СТРАНА…").assertIsDisplayed()
        assertEquals(emptyList<String>(), said)
    }

    @Test fun `another country is looked for by name and opens as a guest`() {
        show()
        country().performClick()
        press("ДРУГАЯ СТРАНА")
        compose.onNode(hasSetTextAction()).performTextInput("франц")
        compose.waitForIdle()
        compose.onNodeWithText("Германия", substring = true).assertDoesNotExist()
        press("Франция")
        assertEquals(listOf("fr"), said)
        assertEquals(listOf("ru", "la", "es"), mine)
    }

    @Test fun `the guest says so and joins the three only in the place the listener names`() {
        guest = "fr"
        show()
        country("Страна: Франция, в гостях, сменить").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("в гостях").assertIsDisplayed()
        press("ДОБАВИТЬ В МОИ ТРИ")
        assertEquals("asked first", emptyList<String>(), said)
        compose.onNodeWithText("Какую страну заменить?").assertIsDisplayed()
        press("Испания")
        assertEquals(listOf("add fr for es"), said)
    }

    @Test fun `with a free place nothing is asked`() {
        guest = "fr"
        mine = listOf("ru", "la")
        show()
        country("Страна: Франция, в гостях, сменить").performClick()
        press("ДОБАВИТЬ В МОИ ТРИ")
        assertEquals(listOf("add fr for null"), said)
    }

    @Test @Config(qualifiers = "w320dp-h640dp-mdpi")
    fun `on a narrow screen with big letters all three parts stay`() {
        show(fontScale = 1.3f)
        for (b in listOf(radio().getUnclippedBoundsInRoot(), country().getUnclippedBoundsInRoot(), box("Рок"))) assertTrue("$b", b.left >= 0.dp && b.right <= 320.dp)
    }

    @Test @Config(qualifiers = "w832dp-h384dp-land-mdpi")
    fun `on the side the same line stands over the list`() {
        show(landscape = true)
        assertTrue(radio().getUnclippedBoundsInRoot().top <= 1.dp)
        assertTrue(box("Рок").bottom <= box("Наше Радио").top)
        country().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Испания").assertIsDisplayed()
    }

    @Test fun `the open list is still open after the phone is turned`() {
        val turn = StateRestorationTester(compose)
        turn.setContent { Genre() }
        country().performClick()
        compose.waitForIdle()
        turn.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("ДРУГАЯ СТРАНА…").assertIsDisplayed()
    }

    @Test fun `every part of the way to a screen leads there`() {
        compose.setContent {
            CompositionLocalProvider(LocalScreenPath provides ScreenPath({ said += "home" }, listOf(Crumb.Screen("Настройки") { said += "settings" }))) {
                HeadedScreen("Страны", {}) {}
            }
        }
        assertTrue(box("НАСТРОЙКИ").height >= 48.dp)
        assertTrue(box("НАСТРОЙКИ").right <= box("Страны").left)
        press("НАСТРОЙКИ")
        radio().performClick()
        assertEquals(listOf("settings", "home"), said)
    }
}
