package app.smradio.ui

import kotlinx.coroutines.flow.MutableStateFlow
import app.smradio.skins.HeaderPhoto
import app.smradio.skins.HeaderPhotoSource
import app.smradio.skins.HeaderSkin
import app.smradio.skins.HeaderSkinStore
import app.smradio.skins.HeaderVideo
import app.smradio.skins.HeaderVideoSource
import app.smradio.skins.LoadedPhoto
import app.smradio.skins.PhotoTurn
import app.smradio.skins.VideoClip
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

/** The header look: off, polaroids or collage; photos are loaded only when wanted and change every hour. */
@OptIn(ExperimentalCoroutinesApi::class)
class HeaderSkinViewModelTest {
    private class MemoryStore(override var headerSkin: HeaderSkin = HeaderSkin.OFF, override var likedPhotos: Set<String> = emptySet()) : HeaderSkinStore {
        override var shownCountry = "la"
        private val turns = mutableMapOf<String, PhotoTurn?>()
        override var photoTurn: PhotoTurn?
            get() = turns[shownCountry]
            set(v) { turns[shownCountry] = v }
    }

    private val country = MutableStateFlow("la")
    private val follows = mutableListOf<Boolean>()
    private val german = (0 until 6).map { HeaderPhoto("de$it", "g$it", "ude$it", "p$it", "a$it", "CC0") }

    private val dispatcher = UnconfinedTestDispatcher()
    private val photos = (0 until 8).map { LoadedPhoto(HeaderPhoto("t$it", "c$it", "u$it", "p$it", "a$it", "CC0"), "/f$it") }
    private val more = (8 until 12).map { HeaderPhoto("t$it", "c$it", "u$it", "p$it", "a$it", "CC0") }
    private var loads = 0
    private var refills = 0
    /** titles of the small copies asked for */
    private val downloads = mutableListOf<String>()
    private var fail = false
    /** these do not load */
    private var broken = emptySet<String>()
    /** titles of the copies kept on the phone from before */
    private var stock = emptySet<String>()
    private var now = 0L
    private var bigFails = false
    /** titles of the photos whose small copy the system has deleted */
    private var gone = emptySet<String>()
    private val source = object : HeaderPhotoSource {
        override suspend fun known(country: String): List<HeaderPhoto> {
            loads++
            if (fail) throw java.io.IOException("offline")
            return if (country == "de") german else if (country == "la") photos.map { it.photo } else emptyList()
        }
        override suspend fun refill(liked: Set<String>, country: String): List<HeaderPhoto> {
            refills++
            return if (country == "de") german else photos.map { it.photo } + more
        }
        override suspend fun small(photo: HeaderPhoto): LoadedPhoto? {
            downloads += photo.title
            if (fail || photo.title in broken) return null
            gone = gone - photo.title
            return LoadedPhoto(photo, "/f" + photo.title.drop(1))
        }
        override suspend fun large(photo: HeaderPhoto): String? = if (bigFails) null else "/big-" + photo.title
        override fun isHere(photo: LoadedPhoto) = photo.photo.title !in gone
        override suspend fun onPhone(photos: List<HeaderPhoto>) =
            photos.filter { it.title in stock && it.title !in gone }.map { LoadedPhoto(it, "/f" + it.title.drop(1)) }
    }

    private val clip = HeaderVideo(VideoClip("v.webm", "Waves", setOf("Venice Beach"), 0, 10), "https://u/v", "https://c/v", "Ann", "CC0")
    private var wifi = true
    private var videoRequests = 0
    private val videos = object : HeaderVideoSource {
        override fun saved() = if (videoRequests > 0) listOf(clip) else emptyList()
        override suspend fun known(): List<HeaderVideo> {
            videoRequests++
            if (fail) throw java.io.IOException("offline")
            return listOf(clip)
        }
        override fun allowed() = wifi
    }
    private val beach = LoadedPhoto(HeaderPhoto("beach", "Venice Beach", "u", "p", "a", "CC0"), "/beach")

    private fun vm(store: MemoryStore = MemoryStore()) =
        HeaderSkinViewModel(store, source, videos, country, onFollow = { follows += it }, io = dispatcher, clock = { now }, random = java.util.Random(1))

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
        assertEquals(12, vm.state.value.credits.size)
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

    // ---- the system cleared the photos while the app lived (the phone, 19.12)

    @Test fun `photos whose files are gone are asked for again and shown`() {
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        val before = vm.state.value.shown
        gone = photos.map { it.photo.title }.toSet()
        now += HeaderSkinViewModel.RETRY_MS
        vm.rotate()
        assertEquals(before, vm.state.value.shown)
    }

    @Test fun `without the network the photos that are left stay, the empty frames go`() {
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        val before = vm.state.value.shown
        gone = setOf(before[0].photo.title)
        fail = true
        now += HeaderSkinViewModel.RETRY_MS
        vm.rotate()
        assertEquals(before.drop(1), vm.state.value.shown)
    }

    @Test fun `photos that did not load are asked for again later, not at once`() {
        fail = true
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        vm.rotate()
        assertEquals(1, loads)
        fail = false
        now += HeaderSkinViewModel.RETRY_MS
        vm.rotate()
        assertEquals(3, vm.state.value.shown.size)
    }

    // ---- hundreds of photos, others every hour

    @Test fun `only the photos to be shown are downloaded`() {
        vm(MemoryStore(HeaderSkin.POLAROID))
        assertEquals(3, downloads.size)
    }

    @Test fun `within the hour the photos stay, also after a restart`() {
        val store = MemoryStore(HeaderSkin.POLAROID)
        val first = vm(store).state.value.shown
        now += HeaderSkinViewModel.PERIOD_MS - 1
        val again = vm(store)
        again.rotate()
        assertEquals(first, again.state.value.shown)
    }

    @Test fun `without the network the hour's end keeps the photos`() {
        val store = MemoryStore(HeaderSkin.POLAROID)
        val vm = vm(store)
        val first = vm.state.value.shown
        val turn = store.photoTurn
        fail = true
        now += HeaderSkinViewModel.PERIOD_MS
        vm.rotate()
        assertEquals(first, vm.state.value.shown)
        assertEquals(turn, store.photoTurn)
    }

    @Test fun `the list grows a little at a time, not at every look`() {
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        assertEquals(1, refills)
        vm.rotate()
        assertEquals(1, refills)
        now += HeaderSkinViewModel.REFILL_MS
        vm.rotate()
        assertEquals(2, refills)
    }

    @Test fun `a held photo with no copy left closes instead of showing an empty frame`() {
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        gone = setOf("t1")
        bigFails = true
        vm.open(photos[1])
        assertEquals(null, vm.state.value.viewing)
    }

    // ---- a short video of the place in the open photo (Wi-Fi only)

    @Test fun `an open photo of a place with a video gets it`() {
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        assertEquals(0, videoRequests)
        vm.open(beach)
        assertEquals(clip, vm.state.value.viewing?.video)
        assertEquals("/big-beach", vm.state.value.viewing?.largePath)
        assertTrue(vm.state.value.credits.any { it.pageUrl == "https://c/v" })
    }

    @Test fun `a place without a video asks for nothing`() {
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        vm.open(photos[0])
        assertEquals(null, vm.state.value.viewing?.video)
        assertEquals(0, videoRequests)
    }

    @Test fun `on a metered network the photo stays a photo`() {
        wifi = false
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        vm.open(beach)
        assertEquals(null, vm.state.value.viewing?.video)
        assertEquals(0, videoRequests)
    }

    @Test fun `a video that does not load leaves the photo`() {
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        fail = true
        vm.open(beach)
        assertEquals(beach, vm.state.value.viewing?.photo)
        assertEquals(null, vm.state.value.viewing?.video)
    }

    @Test fun `closing the photo takes the video away`() {
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        vm.open(beach)
        vm.close()
        assertEquals(null, vm.state.value.viewing)
    }

    // ---- one photo on every place (the phone, 21.12): the new ones did not load, dozens lay on the phone

    private val all = (0 until 8).map { "t$it" }.toSet()

    @Test fun `no new photo loads - different ones from the phone are shown`() {
        broken = all
        stock = all
        val shown = vm(MemoryStore(HeaderSkin.COLLAGE)).state.value.shown
        assertEquals(4, shown.map { it.photo.title }.toSet().size)
    }

    @Test fun `one new photo of four loads - three others come from the phone`() {
        broken = all - "t3"
        stock = all
        val store = MemoryStore(HeaderSkin.COLLAGE)
        store.photoTurn = PhotoTurn(1, 0, listOf("t0", "t1", "t2", "t3"), setOf("t0", "t1", "t2", "t3"))
        val shown = vm(store).state.value.shown.map { it.photo.title }
        assertEquals(4, shown.toSet().size)
        assertTrue("t3" in shown)
    }

    @Test fun `when the network is back the photos of the hour take their places`() {
        broken = setOf("t0", "t1", "t2")
        stock = setOf("t4", "t5", "t6", "t7")
        val store = MemoryStore(HeaderSkin.POLAROID)
        store.photoTurn = PhotoTurn(1, 0, listOf("t0", "t1", "t2"), setOf("t0", "t1", "t2"))
        val vm = vm(store)
        assertTrue(vm.state.value.shown.map { it.photo.title }.all { it in stock })
        broken = emptySet()
        vm.rotate()
        assertTrue("not at every look", vm.state.value.shown.all { it.photo.title in stock })
        now += HeaderSkinViewModel.RETRY_MS
        vm.rotate()
        assertEquals(listOf("t0", "t1", "t2"), vm.state.value.shown.map { it.photo.title })
    }

    @Test fun `only one photo on the phone is still shown`() {
        broken = all
        stock = setOf("t5")
        assertEquals(listOf("t5"), vm(MemoryStore(HeaderSkin.POLAROID)).state.value.shown.map { it.photo.title })
    }

    // ---- the photos of the country listened to (D-227)

    private fun HeaderSkinViewModel.titles() = state.value.shown.map { it.photo.title }

    @Test fun `another country brings its photos at once, not after the hour`() {
        val store = MemoryStore(HeaderSkin.COLLAGE)
        val vm = vm(store)
        now += 1_000
        country.value = "de"
        assertEquals(4, vm.titles().size)
        assertTrue(vm.titles().all { it.startsWith("de") })
        assertEquals("de", store.shownCountry)
        assertTrue("the authors of these photos", vm.state.value.credits.all { it.title.startsWith("de") })
    }

    @Test fun `until its photos are on the phone those before stay, then they change`() {
        val vm = vm(MemoryStore(HeaderSkin.COLLAGE))
        val before = vm.titles()
        broken = german.map { it.title }.toSet()
        country.value = "de"
        assertEquals(before, vm.titles())
        broken = emptySet()
        vm.rotate()
        assertEquals("not at every look", before, vm.titles())
        now += HeaderSkinViewModel.RETRY_MS
        vm.rotate()
        assertTrue(vm.titles().all { it.startsWith("de") })
    }

    @Test fun `a country with no list leaves the photos, and they still change every hour`() {
        val vm = vm(MemoryStore(HeaderSkin.COLLAGE))
        val before = vm.titles()
        country.value = "zz"
        assertEquals(before, vm.titles())
        now += HeaderSkinViewModel.PERIOD_MS
        vm.rotate()
        assertNotEquals(before, vm.titles())
        assertTrue(vm.titles().none { it.startsWith("de") })
    }

    @Test fun `after a restart the photos of the country are there within the hour`() {
        val store = MemoryStore(HeaderSkin.POLAROID)
        vm(store)
        country.value = "de"
        val before = store.photoTurn!!.titles
        assertEquals(before, vm(store).titles())
    }

    @Test fun `the choice of the settings is told on`() {
        val vm = vm()
        assertTrue(vm.state.value.follow)
        vm.setFollow(false)
        assertEquals(listOf(false), follows)
        assertEquals(false, vm.state.value.follow)
    }

    @Test fun `back in the first country`() {
        val vm = vm(MemoryStore(HeaderSkin.POLAROID))
        country.value = "de"
        country.value = "la"
        assertEquals(3, vm.titles().size)
        assertTrue(vm.titles().none { it.startsWith("de") })
    }

    @Test fun `the plain header does not load a country`() {
        val vm = vm()
        country.value = "de"
        assertEquals(0, loads)
        vm.setSkin(HeaderSkin.POLAROID)
        assertTrue(vm.titles().all { it.startsWith("de") })
    }
}
