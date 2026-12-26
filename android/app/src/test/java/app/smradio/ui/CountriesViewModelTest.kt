package app.smradio.ui

import app.smradio.R
import app.smradio.data.CountrySelection
import app.smradio.data.CountryStations
import app.smradio.text.UiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** "Countries" screen: choosing up to three tabs, downloading their stations, adding stations by hand. */
@OptIn(ExperimentalCoroutinesApi::class)
class CountriesViewModelTest {
    private class FakeStations(var now: Long = 100 * DAY) : CountryStations {
        override val syncInfo = MutableStateFlow<Map<String, Pair<Long, Int>>>(emptyMap())
        val synced = mutableListOf<String>()
        var failWith: String? = null
        var added = 1
        override suspend fun syncCountry(code: String): Int {
            failWith?.let { throw java.io.IOException(it) }
            synced += code
            syncInfo.value = syncInfo.value + (code to (now to 10))
            return 10
        }
        override suspend fun addManual(code: String, name: String, address: String, genre: String, freq: String): Int = added
        override suspend fun importText(code: String, text: String): Int = 0
    }

    private class FakeSelection(initial: List<String>) : CountrySelection {
        override val selectedRegions = MutableStateFlow(initial)
        var region = ""
        override suspend fun saveSelectedRegions(ids: List<String>) { selectedRegions.value = ids }
        override suspend fun saveRegion(id: String) { region = id }
    }

    companion object { const val DAY = 24 * 3_600_000L }

    /** resource ids and arguments, enough to check which message was chosen */
    private fun UiText.ids(): String = resolve { id, args -> "[$id]" + args.joinToString(",") }

    private val dispatcher = UnconfinedTestDispatcher()
    private val stations = FakeStations()
    private lateinit var selection: FakeSelection
    private lateinit var vm: CountriesViewModel

    private fun start(selected: List<String>) {
        selection = FakeSelection(selected)
        vm = CountriesViewModel(stations, selection, readFile = { null }, clock = { stations.now })
    }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `at start only countries not refreshed for a day are downloaded, never Los Angeles`() {
        stations.syncInfo.value = mapOf("es" to (stations.now - 2 * DAY to 5), "se" to (stations.now - DAY / 2 to 5))
        start(listOf("la", "es", "se"))
        assertEquals(listOf("es"), stations.synced)
    }

    @Test fun `on the first start the default countries are downloaded, the order does not matter`() {
        start(app.smradio.text.Language.RU.firstCountries)
        assertEquals(listOf("ru", "es"), stations.synced)
    }

    @Test fun `a guest becomes one of the three in the place the listener named, the others stay`() {
        start(listOf("ru", "la", "es"))
        var done = 0
        vm.addToMine("fr", instead = null) { done++ }
        assertEquals("nothing named, nothing changed", listOf("ru", "la", "es"), selection.selectedRegions.value)
        assertEquals("" to 0, selection.region to done)
        vm.addToMine("fr", instead = "la") { done++ }
        assertEquals(listOf("ru", "fr", "es"), selection.selectedRegions.value)
        assertEquals("fr" to 1, selection.region to done)
        assertTrue("downloaded", "fr" in stations.synced)
    }

    @Test fun `opening a tab without stations tries the download again`() {
        stations.failWith = "no network"
        start(app.smradio.text.Language.RU.firstCountries)
        assertEquals(emptyList<String>(), stations.synced)
        stations.failWith = null
        vm.syncIfEmpty("es")
        vm.syncIfEmpty("es")
        vm.syncIfEmpty("la")
        assertEquals("once, and never Los Angeles", listOf("es"), stations.synced)
    }

    @Test fun `a newly ticked country becomes the open tab and is downloaded`() {
        start(listOf("la"))
        vm.toggleCountry("ua")
        assertEquals(listOf("la", "ua"), selection.selectedRegions.value)
        assertEquals("ua", selection.region)
        assertTrue("ua" in stations.synced)
    }

    @Test fun `at most three countries and at least one`() {
        start(listOf("la", "es", "se"))
        vm.toggleCountry("ua")
        assertEquals(listOf("la", "es", "se"), selection.selectedRegions.value)
        start(listOf("la"))
        vm.toggleCountry("la")
        assertEquals(listOf("la"), selection.selectedRegions.value)
    }

    @Test fun `a failed download shows its reason and is not busy`() {
        start(listOf("la"))
        stations.failWith = "timeout"
        vm.syncCountry("ua")
        val s = vm.syncState.value.getValue("ua")
        assertFalse(s.busy)
        assertEquals(UiText.Raw("timeout"), s.error)
    }

    @Test fun `the star changes the favourites and opens nothing`() {
        start(listOf("la", "es"))
        vm.star("ua", instead = null)
        assertEquals(listOf("la", "es", "ua"), selection.selectedRegions.value)
        assertEquals("the open country stays", "", selection.region)
        assertTrue("downloaded", "ua" in stations.synced)
        vm.star("fr", instead = null)
        assertEquals("full: the listener says which one goes", listOf("la", "es", "ua"), selection.selectedRegions.value)
        vm.star("fr", instead = "es")
        assertEquals(listOf("la", "fr", "ua"), selection.selectedRegions.value)
        vm.star("fr", instead = null)
        vm.star("la", instead = null)
        vm.star("ua", instead = null)
        assertEquals("the last one stays", listOf("ua"), selection.selectedRegions.value)
        assertEquals("", selection.region)
    }

    @Test fun `the update tells how many stations each country has, or why it has none`() {
        start(listOf("la"))
        vm.refresh(listOf("la", "es", "es", "ua"))
        assertEquals(listOf("es", "ua"), stations.synced)
        assertFalse(vm.userBusy.value)
        val (text, error) = vm.userMsg.value!!
        assertFalse(error)
        assertTrue(text.ids(), text.ids().contains("Spain") && text.ids().contains("Ukraine") && text.ids().contains("10"))
        stations.failWith = "timeout"
        vm.refresh(listOf("es"))
        assertTrue(vm.userMsg.value!!.second)
        assertTrue(vm.userMsg.value!!.first.ids().contains("timeout"))
    }

    @Test fun `Los Angeles alone has nothing to update and says so`() {
        start(listOf("la"))
        vm.refresh(listOf("la"))
        assertEquals(emptyList<String>(), stations.synced)
        assertTrue(vm.userMsg.value!!.first.ids().contains("[${R.string.countries_la_update}]"))
    }

    @Test fun `a station added by hand reports success, the favourites are not touched`() {
        start(listOf("la"))
        vm.addManualStation("ua", "Радіо", "http://x", "", "")
        val (text, error) = vm.userMsg.value!!
        assertFalse(error)
        assertTrue(text.ids().contains("[${R.string.countries_station_added}]Радіо"))
        assertTrue(text.ids().contains("[${R.string.countries_not_mine}]"))
        assertEquals(listOf("la"), selection.selectedRegions.value)
    }

    @Test fun `a duplicate station is reported as an error`() {
        start(listOf("la"))
        stations.added = 0
        vm.addManualStation("ua", "Радіо", "http://x", "", "")
        assertTrue(vm.userMsg.value!!.second)
    }

    @Test fun `a station without a name is refused`() {
        start(listOf("la"))
        vm.addManualStation("ua", " ", "http://x", "", "")
        val (text, error) = vm.userMsg.value!!
        assertTrue(error)
        assertTrue(text.ids().contains("[${R.string.countries_error_no_name}]"))
    }
}
