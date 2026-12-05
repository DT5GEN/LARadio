package app.smradio.ui

import app.smradio.skins.HeaderPhoto
import app.smradio.skins.HeaderSkin
import app.smradio.skins.HeaderSkinStore
import app.smradio.skins.LoadedPhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The header look: off, polaroids or collage; photos are loaded only when wanted and change every few hours. */
@OptIn(ExperimentalCoroutinesApi::class)
class HeaderSkinViewModelTest {
    private class MemoryStore(override var headerSkin: HeaderSkin = HeaderSkin.OFF) : HeaderSkinStore

    private val dispatcher = UnconfinedTestDispatcher()
    private val photos = (0 until 8).map { LoadedPhoto(HeaderPhoto("t$it", "c$it", "u$it", "p$it", "a$it", "CC0"), "/f$it") }
    private var loads = 0
    private var fail = false
    private var now = 0L
    private val source = app.smradio.skins.HeaderPhotoSource {
        loads++
        if (fail) throw java.io.IOException("offline")
        photos
    }

    private fun vm(store: MemoryStore = MemoryStore()) = HeaderSkinViewModel(store, source, io = dispatcher, clock = { now })

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `the plain header loads nothing`() {
        val vm = vm()
        assertEquals(HeaderSkin.OFF, vm.state.value.skin)
        assertEquals(0, loads)
    }

    @Test fun `choosing polaroids saves the choice and shows three photos`() {
        val store = MemoryStore()
        val vm = vm(store)
        vm.setSkin(HeaderSkin.POLAROID)
        assertEquals(HeaderSkin.POLAROID, store.headerSkin)
        assertEquals(3, vm.state.value.shown.size)
    }

    @Test fun `the collage shows four photos`() {
        val vm = vm(MemoryStore(HeaderSkin.COLLAGE))
        assertEquals(4, vm.state.value.shown.size)
    }

    @Test fun `a saved choice loads the photos at start`() {
        vm(MemoryStore(HeaderSkin.POLAROID))
        assertEquals(1, loads)
    }

    @Test fun `switching between looks does not load again`() {
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        vm.setSkin(HeaderSkin.COLLAGE)
        assertEquals(1, loads)
        assertEquals(4, vm.state.value.shown.size)
    }

    @Test fun `later the header shows other photos`() {
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        val first = vm.state.value.shown
        now += HeaderSkinViewModel.PERIOD_MS
        vm.rotate()
        assertNotEquals(first, vm.state.value.shown)
    }

    @Test fun `turning it off hides the photos`() {
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        vm.setSkin(HeaderSkin.OFF)
        assertTrue(vm.state.value.shown.isEmpty())
    }

    @Test fun `no network leaves the plain header without an error`() {
        fail = true
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        assertTrue(vm.state.value.shown.isEmpty())
        assertEquals(HeaderSkin.POLAROID, vm.state.value.skin)
    }

    @Test fun `the credits list every photo found`() {
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        assertEquals(8, vm.state.value.credits.size)
    }
}
