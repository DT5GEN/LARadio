package app.smradio.weather

import app.smradio.ui.WeatherViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** The weather shown in the corner and used by the glass: fetched every few minutes, or set by hand for a test. */
@OptIn(ExperimentalCoroutinesApi::class)
class WeatherViewModelTest {
    private class FakeSource : WeatherSource {
        var fetches = 0
        var temp = -3.0
        override suspend fun fetch(city: City): Weather {
            fetches++
            return Weather(WeatherNow(temp, 70, 3, true, false), emptyList(), fetches.toLong())
        }
        override suspend fun search(name: String) = listOf(City(name, "", 1.0, 2.0))
    }

    private class MemoryPrefs : WeatherPrefs {
        override var enabled = true
        override var city: City = City("Бишкек", "Киргизия", 42.87, 74.59)
        override var intervalMin = WeatherInterval.DEFAULT_MIN
        override var test: TestWeather? = null
        override var glass = true
        override var glassFull = true
        override var frostStyle = FrostStyle.AUTO
    }

    private val dispatcher = StandardTestDispatcher()
    private val source = FakeSource()
    private val prefs = MemoryPrefs()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `the weather is fetched at once and again after the interval`() = runTest(dispatcher) {
        val vm = WeatherViewModel(source, prefs, io = dispatcher)
        runCurrent()
        assertEquals(1, source.fetches)
        advanceTimeBy(15 * 60_000L + 1)
        assertEquals(2, source.fetches)
        vm.stop()
    }

    @Test fun `switched off it fetches nothing and shows nothing`() = runTest(dispatcher) {
        prefs.enabled = false
        val vm = WeatherViewModel(source, prefs, io = dispatcher)
        advanceTimeBy(60 * 60_000L)
        assertEquals(0, source.fetches)
        assertNull(vm.state.value.weather)
        vm.stop()
    }

    @Test fun `another city or interval is saved and fetched again`() = runTest(dispatcher) {
        val vm = WeatherViewModel(source, prefs, io = dispatcher)
        runCurrent()
        vm.pickCity(City("Oslo", "Norway", 59.9, 10.7))
        runCurrent()
        assertEquals("Oslo", prefs.city.name)
        assertEquals(2, source.fetches)
        vm.stepInterval(+5)
        assertEquals(20, prefs.intervalMin)
        vm.stop()
    }

    @Test fun `a test weather drives the glass instead of the real one`() = runTest(dispatcher) {
        val vm = WeatherViewModel(source, prefs, io = dispatcher)
        runCurrent()
        assertEquals(0.4f, vm.state.value.glass.frost, 0.05f)
        vm.setTest(TestWeather(tempC = -15.0, humidity = 90, fog = false))
        assertEquals(1f, vm.state.value.glass.frost)
        vm.setTest(null)
        assertEquals(0.4f, vm.state.value.glass.frost, 0.05f)
        vm.stop()
    }

    @Test fun `changing the interval does not fetch at once, only at the new pace`() = runTest(dispatcher) {
        val vm = WeatherViewModel(source, prefs, io = dispatcher)
        runCurrent()
        repeat(5) { vm.stepInterval(+5) }
        runCurrent()
        assertEquals(1, source.fetches)
        assertEquals(40, prefs.intervalMin)
        vm.stop()
    }

    @Test fun `the corner shows the test weather while it is on`() = runTest(dispatcher) {
        val vm = WeatherViewModel(source, prefs, io = dispatcher)
        runCurrent()
        vm.setTest(TestWeather(tempC = -12.0, humidity = 90, fog = false))
        assertEquals(-12.0, vm.state.value.shown!!.tempC, 0.001)
        vm.setTest(null)
        assertEquals(-3.0, vm.state.value.shown!!.tempC, 0.001)
        vm.stop()
    }

    @Test fun `the glass can be switched off while the weather stays in the corner`() = runTest(dispatcher) {
        val vm = WeatherViewModel(source, prefs, io = dispatcher)
        runCurrent()
        vm.setGlass(false)
        assertEquals(false, prefs.glass)
        assertEquals(0f, vm.state.value.shownGlass.frost)
        vm.stop()
    }

    @Test fun `the frost pattern is chosen in the test screen and kept`() = runTest(dispatcher) {
        val vm = WeatherViewModel(source, prefs, io = dispatcher)
        vm.setFrostStyle(FrostStyle.MATTE)
        assertEquals(FrostStyle.MATTE, prefs.frostStyle)
        assertEquals(FrostStyle.MATTE, vm.state.value.frostStyle)
        vm.stop()
    }

    @Test fun `a tap on the corner starts wiping a frosted glass, a second tap stops it`() = runTest(dispatcher) {
        val vm = WeatherViewModel(source, prefs, io = dispatcher)
        runCurrent()                                  // −3 °C: frost on the glass
        vm.toggleWiping()
        assertTrue(vm.state.value.wiping)
        vm.toggleWiping()
        assertFalse(vm.state.value.wiping)
        vm.stop()
    }

    @Test fun `a clear glass opens too, to breathe on it`() = runTest(dispatcher) {
        source.temp = 12.0
        val vm = WeatherViewModel(source, prefs, io = dispatcher)
        runCurrent()
        vm.toggleWiping()
        assertTrue(vm.state.value.wiping)
        vm.stop()
    }

    @Test fun `there is a glass layer only with the weather on and the effects chosen, or for a test`() = runTest(dispatcher) {
        prefs.glass = false
        val vm = WeatherViewModel(source, prefs, io = dispatcher)
        runCurrent()
        assertFalse(vm.state.value.glassShown)
        vm.setGlass(true)
        assertTrue(vm.state.value.glassShown)
        assertEquals("seen at once, no new request", 0.4f, vm.state.value.shownGlass.frost, 0.05f)
        assertEquals(1, source.fetches)
        vm.setEnabled(false)
        assertFalse(vm.state.value.glassShown)
        vm.setTest(TestWeather(tempC = -15.0, humidity = 90, fog = false))
        assertTrue(vm.state.value.glassShown)
        vm.stop()
    }

    @Test fun `with the glass switched off a tap opens nothing`() = runTest(dispatcher) {
        prefs.glass = false
        val vm = WeatherViewModel(source, prefs, io = dispatcher)
        runCurrent()
        vm.toggleWiping()
        assertFalse(vm.state.value.wiping)
        vm.stop()
    }

    @Test fun `the glass mode stays when the frost melts and ends when the glass is switched off`() = runTest(dispatcher) {
        val vm = WeatherViewModel(source, prefs, io = dispatcher)
        runCurrent()
        vm.toggleWiping()
        vm.setTest(TestWeather(tempC = 15.0, humidity = 40, fog = false))
        assertTrue(vm.state.value.wiping)
        vm.setTest(null)
        vm.setGlass(false)
        assertFalse(vm.state.value.wiping)
        vm.stop()
    }

    @Test fun `the light glass is not wiped, the whole one is`() = runTest(dispatcher) {
        prefs.glassFull = false
        val vm = WeatherViewModel(source, prefs, io = dispatcher)
        runCurrent()
        assertTrue(vm.state.value.glassShown)
        vm.toggleWiping()
        assertFalse(vm.state.value.wiping)
        vm.setGlassFull(true)
        assertTrue(prefs.glassFull)
        vm.toggleWiping()
        assertTrue(vm.state.value.wiping)
        vm.setGlassFull(false)
        assertFalse("its mode ends with it", vm.state.value.wiping)
        vm.stop()
    }

    @Test fun `the whole glass does not switch the glass on`() = runTest(dispatcher) {
        prefs.glass = false
        val vm = WeatherViewModel(source, prefs, io = dispatcher)
        runCurrent()
        assertFalse(vm.state.value.glassShown)
        vm.toggleWiping()
        assertFalse(vm.state.value.wiping)
        vm.stop()
    }
}
