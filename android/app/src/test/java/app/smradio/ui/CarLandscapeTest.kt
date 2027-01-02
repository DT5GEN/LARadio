package app.smradio.ui

import android.os.BatteryManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Region
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.playback.rec.RecState
import app.smradio.weather.City
import app.smradio.weather.TestWeather
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The car screen in landscape is read from the driver's seat: a big clock at the top of the right column, the buttons
 * under it, and the weather big in the status line, right under ▶ (as on the landscape home screen).
 */
@RunWith(RobolectricTestRunner::class)
// real fonts: the default stand-in measures every text wrong
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w891dp-h411dp-land")
class CarLandscapeTest {
    @get:Rule val compose = createComposeRule()

    private val station = Station(id = "s", name = "ДИСКОТЕКА 90-Х", genres = listOf("g"), streams = listOf(Stream("http://x")))
    private val catalog = Catalog(genres = listOf(Genre("g", "Pop", "Поп")), stations = listOf(station))
    private val cold = WeatherUi(true, City("Kyiv", "UA", 50.0, 30.0), 30, test = TestWeather(-17.0, 80, false))

    @Composable private fun Car(ui: PlayerUi) = CarScreen(
        catalog = catalog, favorites = setOf("s"), ui = ui,
        regions = listOf(Region("ru", nameRu = "Россия"), Region("la", nameRu = "Лос-Анджелес")), regionId = "ru", onRegion = {},
        onPlay = { _, _ -> }, onToggle = {}, onGoLive = null, onPrev = {}, onNext = {}, onExit = {},
        landscape = true, rec = RecState(), onRec = {}, onRecs = {},
        weather = { Box(Modifier.testTag("weather")) { WeatherCorner(cold, {}, {}, WeatherSize.FAR) } },
    )

    private val playing = PlayerUi(stationId = "s", stationName = "ДИСКОТЕКА 90-Х", track = "La Bouche - Sweet Dreams")

    private fun show(ui: PlayerUi = playing) {
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context.getSystemService(BatteryManager::class.java)).setIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY, 100)
        compose.setContent { Car(ui) }
    }

    private fun box(text: String): DpRect = compose.onNode(labelled(text, substring = true)).getUnclippedBoundsInRoot()
    private val clock: SemanticsNodeInteraction get() = compose.onNodeWithTag("landscape-clock", useUnmergedTree = true)
    private val weather: DpRect get() = compose.onNodeWithTag("weather", useUnmergedTree = true).getUnclippedBoundsInRoot()
    private val root: DpRect get() = compose.onRoot().getUnclippedBoundsInRoot()
    private val DpRect.center get() = (left + right) / 2
    private fun near(what: String, a: Dp, b: Dp, within: Float) = assertEquals(what, a.value, b.value, within)

    @Test fun `a big clock with the battery stands at the top of the right column`() {
        show()
        clock.assertIsDisplayed()
        val c = clock.getUnclippedBoundsInRoot()
        val exit = box("ВЫХОД")
        assertTrue("in the right third", c.left >= root.right * 2 / 3 - 1.dp)
        assertTrue("above exit", c.bottom <= exit.top)
        assertTrue("big: ${c.height}", c.height >= 52.dp)
        val battery = box("100%")
        assertTrue("the battery under the clock", battery.top >= c.bottom - 1.dp && battery.bottom <= exit.top)
        near("the clock in the middle of its display", compose.onNodeWithTag("upper-display", useUnmergedTree = true).getUnclippedBoundsInRoot().center, c.center, 12f)
    }

    @Test fun `the weather is big, in the right third, right under the recording`() {
        show()
        val w = weather
        assertTrue("in the right third", w.left >= root.right * 2 / 3 - 1.dp)
        val rec = box("REC")
        assertTrue("under REC: $w, $rec", w.left < rec.right && w.right > rec.left && w.top >= rec.bottom && w.right <= root.right)
        assertTrue("under the buttons", w.top >= box("▶").bottom)
        assertTrue("the track stays at the left", box("Sweet Dreams").right <= root.right * 2 / 3 + 1.dp)
    }

    @Test fun `with no station the weather is where it was`() {
        var ui by mutableStateOf(playing)
        compose.setContent { Car(ui) }
        val was = weather
        ui = PlayerUi()
        compose.waitForIdle()
        assertEquals(was.left.value, weather.left.value, 0.6f); assertEquals(was.top.value, weather.top.value, 0.6f)
    }

    private fun buttonsFit() {
        val column = listOf("ВЫХОД", "ЗАПИСИ", "ТЕКСТ", "REC").map(::box)
        val play = listOf("⏮", "▶", "⏭").map(::box)
        for (a in column) for (b in column) if (a != b) assertTrue("$a over $b", a.bottom <= b.top + 0.5.dp || b.bottom <= a.top + 0.5.dp || a.right <= b.left + 0.5.dp || b.right <= a.left + 0.5.dp)
        for (b in column.take(3)) assertTrue("the keys end above ▶", b.bottom <= play[1].top + 0.5.dp)
        for (b in column) assertTrue("as big as a finger: $b", b.width >= 47.5.dp && b.height >= 47.5.dp)
        for (b in play) assertTrue("$b is not cut", b.top >= 0.dp && b.bottom <= weather.top + 0.5.dp)
        for (b in column + play) assertTrue("$b is inside", b.height > 30.dp && b.bottom <= root.bottom)
        if (compose.onAllNodesWithTag("landscape-clock", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()) return
        assertTrue("the clock is not on exit", clock.getUnclippedBoundsInRoot().bottom <= column[0].top + 0.5.dp)
    }

    @Config(qualifiers = "ru-w640dp-h360dp-land")
    @Test fun `on a small phone the buttons are not cut`() {
        show()
        buttonsFit()
        clock.assertIsDisplayed()
    }

    @Config(qualifiers = "ru-w560dp-h320dp-land")
    @Test fun `on a very low screen the buttons are not cut`() {
        show()
        buttonsFit()
    }

    @Config(qualifiers = "ru-w560dp-h320dp-land")
    @Test fun `on a very low screen the clock stays on the screen and the battery gives way`() {
        show()
        val c = clock.getUnclippedBoundsInRoot()
        assertTrue("on the screen: ${c.top}", c.top >= 0.dp)
        assertTrue("readable: ${c.height}", c.height >= 18.dp)
        val battery = compose.onAllNodesWithText("100%", substring = true).fetchSemanticsNodes()
        if (battery.isNotEmpty()) assertTrue("the battery is not on exit", box("100%").bottom <= box("ВЫХОД").top + 0.5.dp)
    }

    @Test fun `the first frame after the turn may give no room at all`() {
        compose.setContent { Box(Modifier.requiredSize(0.dp, 0.dp)) { Car(playing) } }
        compose.waitForIdle()
    }

    @Test fun `almost no room`() {
        compose.setContent { Box(Modifier.requiredSize(4.dp, 4.dp)) { Car(playing) } }
        compose.waitForIdle()
    }

    @Test fun `without the network the recordings are offered over the status line, the controls stay on the screen`() {
        show(playing.copy(offline = true, offer = app.smradio.playback.OfflineOffer.Offer.RECORDINGS))
        compose.onNodeWithText("ВКЛЮЧИТЬ ЗАПИСИ").assertIsDisplayed()
        compose.onNode(labelled("⏸", substring = true)).assertIsDisplayed()
        clock.assertIsDisplayed()
    }
}
