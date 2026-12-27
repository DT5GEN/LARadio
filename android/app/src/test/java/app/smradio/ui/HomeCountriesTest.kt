package app.smradio.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Region
import app.smradio.data.Station
import app.smradio.data.Stream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Choose countries" stands in the line of the first heading and changes nothing else on the home screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w360dp-h740dp-xhdpi")
class HomeCountriesTest {
    @get:Rule val compose = createComposeRule()

    private val station = Station(id = "s", name = "Хіт ФМ", region = "ua", genres = listOf("pop"), streams = listOf(Stream("http://x")))
    private val genres = listOf(Genre("pop", "Pop", "Поп", 1), Genre("rock", "Rock", "Рок", 2))
    private val three = listOf(Region("la", nameRu = "Лос-Анджелес"), Region("ua", nameRu = "Украина"), Region("se", nameRu = "Швеция"))
    private var button by mutableStateOf(true)
    private val events = mutableListOf<String>()

    private fun show(favorite: Boolean = true, empty: Boolean = false, regions: List<Region> = three, landscape: Boolean = false, font: Float = 1f) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, font)) {
            Box(Modifier.fillMaxSize().background(Bg).testTag("all")) {
                HomeScreen(
                    catalog = if (empty) Catalog() else Catalog(genres = genres, stations = listOf(station)), regions = regions, regionId = "ua",
                    onRegion = { events += "region $it" }, favorites = if (favorite) setOf("s") else emptySet(), currentId = null, landscape = landscape,
                    onGenre = { events += "genre ${it.id}" }, onSettings = {}, onCar = {}, onRecs = {}, onCountries = { events += "countries" },
                    onPlay = { s, _ -> events += "play ${s.id}" }, onFavorite = {}, onOfficial = {}, countriesButton = button,
                )
            }
        }
    }

    private fun link() = compose.onNodeWithContentDescription("Выбрать страны")
    private fun text(t: String) = compose.onNodeWithText(t, useUnmergedTree = true).getUnclippedBoundsInRoot()

    @Test fun `it stands on the right in the line of the favourites`() {
        show()
        assertEquals(text("ИЗБРАННОЕ").top.value, text("ВЫБРАТЬ СТРАНЫ").top.value, 0.6f)
        assertTrue(link().getUnclippedBoundsInRoot().right >= 340.dp)
    }

    @Test fun `without favourites it stands in the line of the genres`() {
        show(favorite = false)
        assertEquals(text("ЖАНРЫ").top.value, text("ВЫБРАТЬ СТРАНЫ").top.value, 0.6f)
    }

    @Test fun `an empty country has the line without a heading`() {
        show(favorite = false, empty = true)
        link().assertIsDisplayed()
        assertTrue(text("ВЫБРАТЬ СТРАНЫ").top > text(" Украина").bottom)
    }

    @Test fun `the words and the globe open the countries, the neighbours keep their own taps`() {
        show()
        val area = link().getUnclippedBoundsInRoot()
        assertTrue("$area", area.height >= 39.5.dp)
        link().performTouchInput { click(Offset(4f, height / 2f)) }
        link().performTouchInput { click(Offset(width - 4f, height / 2f)) }
        // the whole height of it, up to its edges
        link().performTouchInput { click(Offset(width / 2f, 2f)) }
        link().performTouchInput { click(Offset(width / 2f, height - 2f)) }
        assertEquals(List(4) { "countries" }, events)
        events.clear()
        compose.onNodeWithText("Швеция", substring = true).performTouchInput { click(Offset(width / 2f, height - 2f)) }
        compose.onNodeWithText("Хіт ФМ").performTouchInput { click(Offset(width * 0.6f, 2f)) }
        assertEquals(listOf("region se", "play s"), events)
    }

    @Test fun `with big letters of the system only the globe is left`() {
        show(font = 2f)
        compose.onNodeWithText("ВЫБРАТЬ СТРАНЫ", useUnmergedTree = true).assertDoesNotExist()
        link().assertIsDisplayed()
        assertTrue(link().getUnclippedBoundsInRoot().width >= 40.dp)
    }

    @Test fun `hidden in the settings it is not there`() {
        button = false
        show()
        link().assertDoesNotExist()
        compose.onNodeWithText("ИЗБРАННОЕ").assertIsDisplayed()
    }

    @Test fun `with one country it is there too`() {
        show(regions = three.take(1))
        link().assertIsDisplayed()
    }

    private fun picture(): Bitmap = compose.onNodeWithTag("all").captureToImage().asAndroidBitmap()

    private fun nothingElseChanges(landscape: Boolean) {
        show(landscape = landscape)
        val with = picture()
        val area = link().getUnclippedBoundsInRoot()
        compose.runOnIdle { button = false }
        compose.waitForIdle()
        val without = picture()
        var changed = 0
        for (y in 0 until with.height) for (x in 0 until with.width) if (with.getPixel(x, y) != without.getPixel(x, y)) {
            changed++
            assertTrue("$x, $y", x / 2f >= area.left.value - 4 && y / 2f in area.top.value..area.bottom.value)
        }
        assertTrue("the words are drawn", changed > 100)
    }

    @Test fun `nothing else on the screen moves by a pixel`() = nothingElseChanges(landscape = false)

    @Test
    @Config(qualifiers = "ru-w832dp-h384dp-land-xhdpi")
    fun `on the side nothing else moves either`() = nothingElseChanges(landscape = true)
}
