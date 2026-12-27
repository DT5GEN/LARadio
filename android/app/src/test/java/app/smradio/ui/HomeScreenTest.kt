package app.smradio.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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

/** The portrait home screen: the header buttons, the country tabs, favourites and genre tiles lead where they say. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w411dp-h891dp")
class HomeScreenTest {
    @get:Rule val compose = createComposeRule()

    private val hit = Station(id = "hit", name = "Хіт ФМ", region = "ua", genres = listOf("pop"), streams = listOf(Stream("http://hit")))
    private val silent = Station(id = "silent", name = "Тиша ФМ", region = "ua", genres = listOf("pop"), officialPlayer = "https://silent")
    private val catalog = Catalog(genres = listOf(Genre("pop", "Pop", "Поп", 1), Genre("rock", "Rock", "Рок", 2)), stations = listOf(hit, silent))

    private val events = mutableListOf<String>()

    private fun show() = compose.setContent {
        HomeScreen(
            catalog = catalog, regions = listOf(Region("ua", nameRu = "Украина"), Region("ru", nameRu = "Россия")), regionId = "ua",
            onRegion = { events += "region $it" }, favorites = setOf("hit", "silent"), currentId = null, landscape = false,
            onGenre = { events += "genre ${it.id}" }, onSettings = { events += "settings" }, onCar = { events += "car" }, onRecs = { events += "recs" },
            onCountries = { events += "countries" }, onPlay = { s, list -> events += "play ${s.id} of ${list.map { it.id }}" },
            onFavorite = { events += "heart $it" }, onOfficial = { events += "official $it" },
        )
    }

    @Test fun `the header buttons open their screens`() {
        show()
        compose.onNodeWithText("ЗАПИСИ").performClick()
        compose.onNodeWithText("МАШИНА").performClick()
        compose.onNodeWithText("НАСТРОЙКИ").performClick()
        assertEquals(listOf("recs", "car", "settings"), events)
    }

    @Test fun `a country tab switches the country`() {
        show()
        compose.onNodeWithText("Россия", substring = true).performClick()
        assertEquals(listOf("region ru"), events)
    }

    @Test fun `a favourite plays among the favourites, its heart takes it out`() {
        show()
        compose.onNodeWithText("Хіт ФМ").performClick()
        compose.onAllNodesWithText("♥")[0].performClick()
        assertEquals(listOf("play hit of [hit, silent]", "heart hit"), events)
    }

    @Test fun `a station without a stream opens its official player`() {
        show()
        compose.onNodeWithText("Тиша ФМ").performClick()
        assertEquals(listOf("official silent"), events)
    }

    @Test fun `a genre tile counts its stations and opens the genre`() {
        show()
        assertTrue(compose.onAllNodesWithText("2 ст.", substring = true).fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithText("Рок").performClick()
        assertEquals(listOf("genre rock"), events)
    }

    private fun empty(sync: CountrySyncState) = compose.setContent {
        HomeScreen(
            catalog = Catalog(), regions = listOf(Region("es", nameRu = "Испания"), Region("ru", nameRu = "Россия")), regionId = "es",
            onRegion = {}, favorites = emptySet(), currentId = null, landscape = false,
            onGenre = {}, onSettings = {}, onCar = {}, onRecs = {}, onCountries = {}, onPlay = { _, _ -> }, onFavorite = {}, onOfficial = {},
            sync = sync, onSync = { events += "sync" },
        )
    }

    @Test fun `a country without stations says they are being downloaded`() {
        empty(CountrySyncState(busy = true))
        compose.onNodeWithText("Загружаю станции", substring = true).assertExists()
        compose.onNodeWithText("ОБНОВИТЬ").assertDoesNotExist()
    }

    @Test fun `without the network the empty country says so and offers to try again`() {
        empty(CountrySyncState(error = app.smradio.text.UiText.Raw("de1: timeout")))
        compose.onNodeWithText("Проверьте интернет", substring = true).assertExists()
        compose.onNodeWithText("de1", substring = true).assertDoesNotExist()
        compose.onNodeWithText("ОБНОВИТЬ").performClick()
        assertEquals(listOf("sync"), events)
    }
}
