package app.smradio.ui

import android.content.Intent
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import app.smradio.data.Station
import app.smradio.data.StationFinder
import app.smradio.data.Stream
import app.smradio.playback.StationLink
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A station that came by a link (D-228): found or not, and nothing is kept or played before a button. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SharedStationViewModelTest {
    private class Finder : StationFinder {
        var here: Station? = null
        var answer = CompletableDeferred<Station?>()
        val kept = mutableListOf<String>()
        var asked = 0
        override fun known(link: StationLink) = here
        override suspend fun find(link: StationLink): Station? { asked++; return answer.await() }
        override suspend fun keep(station: Station) { kept += station.id }
    }

    private val finder = Finder()
    private val saved = SavedStateHandle()
    private val station = Station("rb-de-0123abcd", "Real name", region = "de", streams = listOf(Stream("https://x/a.mp3")))
    private val address = "https://dt5gen.github.io/LARadio/s/?id=rb-de-0123abcd&c=de&n=Name%20of%20the%20link"
    private fun vm(handle: SavedStateHandle = saved) = SharedStationViewModel(finder, handle)

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `a station of the catalog is offered at once, by the name of the catalog`() {
        finder.here = station
        val vm = vm().apply { open(address) }
        assertEquals("Real name", vm.state.value?.station?.name)
        assertEquals(0, finder.asked)
        assertTrue("nothing is kept until a button", finder.kept.isEmpty())
    }

    @Test fun `an unknown one is looked for, then offered`() {
        val vm = vm().apply { open(address) }
        assertTrue(vm.state.value!!.searching)
        assertEquals("Name of the link", vm.state.value?.link?.name)
        finder.answer.complete(station)
        assertEquals(station, vm.state.value?.station)
        assertFalse(vm.state.value!!.searching)
        assertTrue(finder.kept.isEmpty())
        val used = mutableListOf<String>()
        vm.take { used += it.id }
        assertEquals(listOf(station.id), finder.kept)
        assertEquals(listOf(station.id), used)
    }

    @Test fun `there is none, and there is no network`() {
        val vm = vm().apply { open(address) }
        finder.answer.complete(null)
        assertTrue(vm.state.value!!.missing)
        finder.answer = CompletableDeferred<Station?>().apply { completeExceptionally(java.io.IOException("offline")) }
        vm.retry()
        assertNotNull(vm.state.value?.error)
        assertFalse(vm.state.value!!.missing)
        finder.answer = CompletableDeferred(station)
        vm.retry()
        assertEquals(station, vm.state.value?.station)
    }

    @Test fun `closed while it looks, it does not come back`() {
        val vm = vm().apply { open(address) }
        vm.close()
        finder.answer.complete(station)
        assertNull(vm.state.value)
    }

    @Test fun `a spoiled link says so`() {
        val vm = vm().apply { open("https://dt5gen.github.io/LARadio/s/?id=../x&c=de") }
        assertNull(vm.state.value!!.link)
        assertEquals(0, finder.asked)
    }

    @Test fun `an open window comes back with the app, a closed one does not`() {
        finder.here = station
        val vm = vm().apply { open(address) }
        assertEquals(station, vm(saved).state.value?.station)
        vm.close()
        assertNull(vm(saved).state.value)
    }

    // ---- the intent

    private fun intent(a: String) = Intent(Intent.ACTION_VIEW, a.toUri())

    @Test fun `the address is taken at a cold start and in the open app`() {
        assertEquals(address, SharedStationViewModel.addressOf(intent(address), restored = false))
        val own = "smradio://station?id=kcrw&c=la&n=KCRW"
        assertEquals(own, SharedStationViewModel.addressOf(intent(own), restored = false))
    }

    @Test fun `the same intent opens nothing the second time`() {
        val i = intent(address)
        assertNotNull(SharedStationViewModel.addressOf(i, restored = false))
        assertNull(SharedStationViewModel.addressOf(i, restored = false))
        assertNull("after a turn", SharedStationViewModel.addressOf(intent(address), restored = true))
        assertNull("from the recent apps", SharedStationViewModel.addressOf(intent(address).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY), restored = false))
        assertNotNull("the link was pressed again", SharedStationViewModel.addressOf(intent(address), restored = false))
    }

    @Test fun `other intents are not links`() {
        assertNull(SharedStationViewModel.addressOf(null, restored = false))
        assertNull(SharedStationViewModel.addressOf(Intent(Intent.ACTION_MAIN), restored = false))
        assertNull(SharedStationViewModel.addressOf(intent("https://example.org/"), restored = false))
        assertNull(SharedStationViewModel.addressOf(Intent(Intent.ACTION_SEND, address.toUri()), restored = false))
    }

    @Test fun `the manifest gives the app its links and nothing else of the site`() {
        val pm = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>().packageManager
        fun opens(a: String) = pm.queryIntentActivities(intent(a).addCategory(Intent.CATEGORY_BROWSABLE), 0).any { it.activityInfo.name.endsWith("RadioActivity") }
        for (a in listOf(address, address.replace("/s/?", "/s?"), "smradio://station?id=kcrw&c=la")) assertTrue(a, opens(a))
        for (a in listOf("https://dt5gen.github.io/LARadio/stations.json", "https://dt5gen.github.io/", "smradio://other")) assertFalse(a, opens(a))
    }
}
