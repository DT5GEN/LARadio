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
    private class MemoryStore(override var headerSkin: HeaderSkin = HeaderSkin.OFF, override var likedPhotos: Set<String> = emptySet()) : HeaderSkinStore

    private val dispatcher = UnconfinedTestDispatcher()
    private val photos = (0 until 8).map { LoadedPhoto(HeaderPhoto("t$it", "c$it", "u$it", "p$it", "a$it", "CC0"), "/f$it") }
    private var loads = 0
    private var fail = false
    private var now = 0L
    private var bigFails = false
    private val source = object : app.smradio.skins.HeaderPhotoSource {
        override suspend fun load(): List<LoadedPhoto> {
            loads++
            if (fail) throw java.io.IOException("offline")
            return photos
        }
        override suspend fun large(photo: HeaderPhoto): String? = if (bigFails) null else "/big-" + photo.title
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

    // ---- holding a photo opens it big; a like for fun (user 06.12)

    @Test fun `holding a photo opens it and the bigger copy follows`() {
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        vm.open(photos[2])
        assertEquals(photos[2], vm.state.value.viewing?.photo)
        assertEquals("/big-t2", vm.state.value.viewing?.largePath)
    }

    @Test fun `without the bigger copy the small one is shown`() {
        bigFails = true
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        vm.open(photos[1])
        assertEquals(photos[1], vm.state.value.viewing?.photo)
        assertEquals(null, vm.state.value.viewing?.largePath)
    }

    @Test fun `a tap closes the photo`() {
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        vm.open(photos[0])
        vm.close()
        assertEquals(null, vm.state.value.viewing)
    }

    @Test fun `a like is kept between launches and can be taken back`() {
        val store = MemoryStore(HeaderSkin.POLAROID)
        val vm = vm(store)
        vm.open(photos[0])
        vm.toggleLike()
        assertEquals(setOf("t0"), store.likedPhotos)
        assertTrue("t0" in vm.state.value.liked)
        vm.toggleLike()
        assertTrue(store.likedPhotos.isEmpty())
    }
}
