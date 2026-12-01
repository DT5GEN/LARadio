package app.smradio.ui

import app.smradio.data.ProxyConfig
import app.smradio.data.ProxyProfile
import app.smradio.data.ProxyRouter
import app.smradio.data.RoutingControl
import app.smradio.text.UiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Hidden routing screen logic, with a fake router instead of the real network and Xray core. */
@OptIn(ExperimentalCoroutinesApi::class)
class RoutingViewModelTest {
    private class FakeRouting : RoutingControl {
        override val config = MutableStateFlow(ProxyConfig(profiles = listOf(ProxyProfile("a", "socks5://a:1"), ProxyProfile("b", "socks5://b:2"))))
        val tested = mutableListOf<Int>()
        override fun setMode(m: Int) { config.value = config.value.copy(mode = m) }
        override fun setLocked(id: String, on: Boolean) {
            config.value = config.value.copy(lockedRegions = if (on) config.value.lockedRegions + id else config.value.lockedRegions - id)
        }
        override fun importText(text: String, name: String) = ProxyRouter.ImportReport(1, 1, 0, emptyList(), emptyList())
        override fun remove(index: Int) { config.value = config.value.copy(profiles = config.value.profiles.filterIndexed { i, _ -> i != index }) }
        override fun test(i: Int): UiText { tested += i; return UiText.Raw("✓ $i") }
    }

    private val dispatcher = UnconfinedTestDispatcher()
    private val routing = FakeRouting()
    private lateinit var vm: RoutingViewModel

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = RoutingViewModel(routing, io = dispatcher)
    }

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `a test result appears next to its profile`() {
        vm.test(1)
        assertEquals(UiText.Raw("✓ 1"), vm.tests.value[1])
    }

    @Test fun `test all checks every profile`() {
        vm.testAll()
        assertEquals(listOf(0, 1), routing.tested)
        assertEquals(2, vm.tests.value.size)
    }

    @Test fun `removing a profile clears the old results, their numbers no longer match`() {
        vm.testAll()
        vm.remove(0)
        assertTrue(vm.tests.value.isEmpty())
        assertEquals(1, vm.config.value.profiles.size)
    }

    @Test fun `mode and country locks go to the router`() {
        vm.setMode(2)
        vm.setCountryLock("ua", true)
        assertEquals(2, vm.config.value.mode)
        assertEquals(listOf("ua"), vm.config.value.lockedRegions)
    }

    @Test fun `import returns the report shown on the screen`() =
        assertTrue(vm.importLinks("", "socks5://c:3").resolve { id, _ -> "$id" }.isNotEmpty())
}
