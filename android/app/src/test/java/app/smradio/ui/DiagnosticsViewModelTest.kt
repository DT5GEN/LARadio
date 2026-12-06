package app.smradio.ui

import app.smradio.data.Catalog
import app.smradio.data.ScanState
import app.smradio.data.Settings
import app.smradio.data.SettingsRepository
import app.smradio.data.StationCatalog
import app.smradio.data.StationScan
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

/** The station check, hiding unavailable stations and the log, tested with fakes and virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class DiagnosticsViewModelTest {
    private class FakeScan : StationScan {
        override val state = MutableStateFlow(ScanState())
        override var running = false
        val starts = mutableListOf<Pair<Set<String>, Boolean>>()
        var stops = 0
        override fun start(regions: Set<String>, force: Boolean) { starts += regions to force }
        override fun stop() { stops++ }
    }

    private class FakeCatalog : StationCatalog {
        override val catalog = MutableStateFlow(Catalog())
        override val full: Catalog get() = catalog.value
        override var hideDead = true
        override suspend fun refresh() = Unit
    }

    private class FakeSettings : SettingsRepository {
        override val settings = MutableStateFlow(Settings())
        override fun update(block: (Settings) -> Settings) { settings.value = block(settings.value) }
    }

    private val dispatcher = UnconfinedTestDispatcher()
    private val scan = FakeScan()
    private val catalog = FakeCatalog()
    private val settings = FakeSettings()
    private val regions = MutableStateFlow(listOf("la", "se"))
    private val visible = MutableStateFlow(true)
    private val shared = mutableListOf<Int>()
    private var shareFails = false

    private fun vm() = DiagnosticsViewModel(scan, catalog, settings, regions, visible) { m ->
        if (shareFails) throw IllegalStateException("no share sheet")
        shared += m
    }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `turning the check on saves it and checks the chosen countries`() {
        settings.settings.value = Settings(healthScan = false)
        val vm = vm()
        vm.setHealthScan(true)
        assertTrue(settings.settings.value.healthScan)
        assertEquals(listOf(setOf("la", "se") to false), scan.starts)
    }

    @Test fun `turning the check off stops it`() {
        val vm = vm()
        vm.setHealthScan(false)
        assertFalse(settings.settings.value.healthScan)
        assertEquals(1, scan.stops)
        assertTrue(scan.starts.isEmpty())
    }

    @Test fun `check now runs even with the background check off`() {
        settings.settings.value = Settings(healthScan = false)
        vm().scanNow()
        assertEquals(listOf(setOf("la", "se") to true), scan.starts)
    }

    @Test fun `hiding unavailable stations reaches the catalog and the settings`() {
        val vm = vm()
        vm.setHideDead(false)
        assertFalse(catalog.hideDead)
        assertFalse(settings.settings.value.hideDead)
    }

    @Test fun `the saved hide setting is applied at start`() {
        settings.settings.value = Settings(hideDead = false)
        vm()
        assertFalse(catalog.hideDead)
    }

    @Test fun `the background check starts after a while and only on screen`() {
        vm()
        dispatcher.scheduler.advanceTimeBy(DiagnosticsViewModel.FIRST_SCAN_MS - 1)
        assertTrue(scan.starts.isEmpty())
        dispatcher.scheduler.advanceTimeBy(2)
        assertEquals(1, scan.starts.size)
        visible.value = false
        dispatcher.scheduler.advanceTimeBy(DiagnosticsViewModel.SCAN_EVERY_MS)
        assertEquals(1, scan.starts.size)
    }

    @Test fun `a check already running is not started again`() {
        scan.running = true
        vm()
        dispatcher.scheduler.advanceTimeBy(DiagnosticsViewModel.FIRST_SCAN_MS + 1)
        assertTrue(scan.starts.isEmpty())
    }

    @Test fun `the log is shared and a failing share sheet does not crash`() {
        val vm = vm()
        vm.shareLog(5)
        shareFails = true
        vm.shareLog(15)
        assertEquals(listOf(5), shared)
    }
}
