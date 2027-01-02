package app.smradio.ui

import android.os.BatteryManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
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
import app.smradio.text.UiText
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
 * The landscape home screen is read from 80-90 cm in the car: centred tiles, bigger names, a clock over the side
 * buttons. The portrait screen stays as it was.
 */
@RunWith(RobolectricTestRunner::class)
// real fonts: the default stand-in measures every text wrong
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w832dp-h384dp-land")
class LandscapeHomeTest {
    @get:Rule val compose = createComposeRule()

    private val names = listOf("Джаз", "Рок", "Кантри", "Новости", "Фолк")
    private fun catalog(genres: Int, favorite: Boolean = false) = Catalog(
        genres = names.take(genres).mapIndexed { i, n -> Genre(id = "g$i", name = n, nameRu = n, order = i) },
        stations = if (favorite) listOf(Station(id = "s", name = "Хіт ФМ", description = "pop", streams = listOf(Stream("http://x")))) else emptyList(),
    )

    private var landscape by mutableStateOf(true)
    private var canBack by mutableStateOf(false)
    /** null: asked from the phone */
    private var phone: PhoneState? = null
    private var digits = SegmentStyle.OFF

    @Composable private fun Home(catalog: Catalog) = HomeScreen(
        catalog = catalog, regions = listOf(Region("ru", nameRu = "Россия"), Region("ua", nameRu = "Украина")), regionId = "ua", onRegion = {},
        favorites = setOf("s"), currentId = null, landscape = landscape, onGenre = {}, onSettings = {}, onCar = {}, onRecs = {},
        onCountries = {}, onPlay = { _, _ -> }, onFavorite = {}, onOfficial = {},
    )

    private fun showHome(catalog: Catalog) = compose.setContent { Home(catalog) }

    /** The whole landscape screen at the scale [AppRoot] gives it. */
    private fun showShell(weather: (@Composable () -> Unit)? = null) = compose.setContent {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density * 0.85f, d.fontScale), LocalPhoneState provides phone, LocalSegments provides digits) {
            LandscapeShell(
                ui = PlayerUi(stationId = "s", stationName = "Хіт ФМ", info = UiText.Raw("32K · MP3")), eqOn = false, rec = RecState(), onRec = {}, canBack = canBack, onBack = {},
                onToggle = {}, onGoLive = null, onPrev = {}, onNext = {}, onEq = {}, onSettings = {}, onCar = {}, onRecs = {}, onOfficial = {},
                weather = weather,
            ) { Home(catalog(5)) }
        }
    }

    /** A tile, a row or a button: the clickable node that carries the text. */
    private fun box(text: String): DpRect = compose.onNode(labelled(text, substring = true)).getUnclippedBoundsInRoot()
    /** The text itself. */
    private fun text(text: String): DpRect = compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()
    private val DpRect.center get() = (left + right) / 2
    private fun near(what: String, a: androidx.compose.ui.unit.Dp, b: androidx.compose.ui.unit.Dp) = assertEquals(what, a.value, b.value, 1.5f)

    @Test fun `the name of a genre stands in the middle of its tile`() {
        showHome(catalog(3))
        for (n in names.take(3)) near(n, box(n).center, text(n).center)
    }

    @Test fun `a tile alone in the last row has the usual width and stands in the middle`() {
        showHome(catalog(4))
        near("width", box("Джаз").width, box("Новости").width)
        near("under the middle tile", box("Рок").center, box("Новости").center)
    }

    @Test fun `two tiles in the last row keep the usual width`() {
        showHome(catalog(5))
        near("width", box("Джаз").width, box("Фолк").width)
        near("symmetric", box("Рок").center, (box("Новости").center + box("Фолк").center) / 2)
    }

    @Test fun `a favourite - the name in the middle, the frequency and the heart at the sides`() {
        showHome(catalog(3, favorite = true))
        val row = box("Хіт ФМ")
        near("name", row.center, text("Хіт ФМ").center)
        assertTrue(text("WEB").left - row.left < 20.dp)
        assertTrue(row.right - text("♥").right < 30.dp)
    }

    @Test fun `the country tabs and the favourite are bigger than in portrait`() {
        showHome(catalog(3, favorite = true))
        val tab = text(" Украина").height
        val name = text("Хіт ФМ").height
        landscape = false
        compose.waitForIdle()
        assertTrue("tab $tab", tab > text(" Украина").height * 1.2f)
        assertTrue("name $name", name > text("Хіт ФМ").height * 1.15f)
    }

    @Test fun `in portrait the tiles stay as they were`() {
        landscape = false
        showHome(catalog(3))
        near("the last tile at the left edge", box("Джаз").left, box("Кантри").left)
        assertTrue("the name at the left", text("Джаз").center < box("Джаз").center)
    }

    private fun tagged(tag: String): DpRect = compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()
    private val clock: SemanticsNodeInteraction get() = compose.onNodeWithTag("landscape-clock", useUnmergedTree = true)

    @Test fun `a big clock stands over the side buttons`() {
        showShell()
        clock.assertIsDisplayed()
        val c = clock.getUnclippedBoundsInRoot()
        assertTrue("above the keys", c.bottom <= box("EQ").top)
        // ▶ is 52 dp at the 0.85 scale
        assertTrue("as high as ▶: ${c.height}", c.height >= 38.dp)
        near("in the middle of its display", tagged("upper-display").center, c.center)
    }

    @Config(qualifiers = "ru-w640dp-h360dp-land")
    @Test fun `the battery stands in the middle under the clock and the weather only in the status line`() {
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context.getSystemService(BatteryManager::class.java)).setIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY, 100)
        val cold = WeatherUi(true, City("Kyiv", "UA", 50.0, 30.0), 30, test = TestWeather(-17.0, 80, false))
        showShell(weather = { WeatherCorner(cold, {}, {}, WeatherSize.FAR) })
        val battery = compose.onNodeWithTag("battery", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val digits = clock.getUnclippedBoundsInRoot()
        near("centred under the digits", digits.center, battery.center)
        assertTrue("under the clock", battery.top >= digits.bottom - 1.dp)
        assertTrue("above REC", battery.bottom <= box("REC").top)
        assertEquals("one weather", 1, compose.onAllNodesWithText("−17°", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertTrue("on the lower display", text("−17°").top > box("▶").bottom)
    }

    @Test fun `with back the clock is smaller, stands over it and nothing moves`() {
        phone = PhoneState(87)
        digits = SegmentStyle.AMBER
        showShell()
        val rec = box("REC")
        val big = clock.getUnclippedBoundsInRoot()
        canBack = true
        compose.waitForIdle()
        val back = box("НАЗАД")
        val c = clock.getUnclippedBoundsInRoot()
        assertEquals(rec, box("REC"))
        assertTrue("back is not on REC", back.bottom <= rec.top)
        assertTrue("back is not squeezed", back.height >= box("EQ").height - 0.5.dp)
        assertTrue("above back", c.bottom <= back.top && c.top >= 0.dp)
        assertTrue("readable: ${c.height}", c.height >= 18.dp && c.height < big.height)
        // one line: the time, the battery, the percent, in the middle of the panel together
        val battery = compose.onNodeWithTag("battery", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("after the time", battery.left >= c.right)
        near("level", (c.top + c.bottom) / 2, (battery.top + battery.bottom) / 2)
        assertTrue("lower than the digits", text("87%").height <= c.height)
        near("in the middle of the panel", back.center, (c.left + battery.right) / 2)
    }

    @Test fun `the percent gives way first, then the battery, the time never`() {
        fun fit(wide: Int) = ClockRowFit.of(wide.dp, time = 80.dp, battery = 30.dp, percent = 35.dp, gap = 10.dp, near = 5.dp)
        assertEquals(ClockRowFit.PERCENT, fit(160))
        assertEquals(ClockRowFit.BATTERY, fit(159))
        assertEquals(ClockRowFit.BATTERY, fit(120))
        assertEquals(ClockRowFit.TIME, fit(119))
        assertEquals(ClockRowFit.TIME, fit(10))
    }

    @Config(qualifiers = "ru-w640dp-h360dp-land")
    @Test fun `on a small phone the clock stands beside back`() {
        canBack = true
        showShell()
        val back = box("НАЗАД")
        val c = clock.getUnclippedBoundsInRoot()
        assertTrue("back is not squeezed", back.height >= box("EQ").height - 0.5.dp)
        assertTrue("back is not on REC", back.bottom <= box("REC").top)
        assertTrue("no overlap", c.bottom <= back.top || c.left >= back.right)
        assertTrue("inside the panel", c.top >= 0.dp && c.right <= box("REC").right + 0.5.dp)
        assertTrue("readable: ${c.height}", c.height >= 12.dp)
    }

    @Test fun `the weather stands under the recording, the bars from the first key to it, no word of the stream`() {
        val cold = WeatherUi(true, City("Kyiv", "UA", 50.0, 30.0), 30, test = TestWeather(-17.0, 80, false))
        showShell(weather = { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.testTag("weather")) { WeatherCorner(cold, {}, {}, WeatherSize.FAR) } })
        val w = compose.onNodeWithTag("weather", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val rec = box("REC")
        assertTrue("under REC: $w, $rec", w.left < rec.right && w.right > rec.left && w.top >= rec.bottom)
        val bars = tagged("side-bars")
        assertTrue("$bars", bars.left >= box("⏮").left - 0.5.dp && bars.right <= w.left)
        assertEquals(0, compose.onAllNodesWithText("32K", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Config(qualifiers = "ru-w640dp-h360dp-land")
    @Test fun `on a small phone the buttons keep their height and nothing overlaps`() {
        showShell()
        val column = listOf("EQ", "REC", "ЗАПИСИ", "МАШИНА", "НАСТРОЙКИ").map(::box)
        for (b in column) assertTrue("as high as a finger: $b", b.height >= 47.5.dp)
        for (a in column) for (b in column) if (a != b) assertTrue("$a over $b", a.bottom <= b.top + 0.5.dp || b.bottom <= a.top + 0.5.dp || a.right <= b.left + 0.5.dp || b.right <= a.left + 0.5.dp)
        assertTrue("the buttons end above ▶", column.last().bottom <= box("▶").top)
        val c = clock.getUnclippedBoundsInRoot()
        assertTrue("the clock is inside the panel", c.top >= 0.dp && c.left >= column[0].left && c.right <= column[1].right && c.bottom <= column[0].top)
    }
}
