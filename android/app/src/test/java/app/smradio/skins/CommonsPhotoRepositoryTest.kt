package app.smradio.skins

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

/**
 * The header photos on the phone with the network replaced by a script: the hand-picked list first, then the places a
 * few at a time (Commons answers about ten requests in a row), small copies only of the photos asked for. The system may clear the cache together with
 * its folder while the app lives (the phone's log of 19.12): the photos must come back without a restart.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CommonsPhotoRepositoryTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private var offline = false
    private var imageType = "image/jpeg"

    private var refused = false
    private var now = 1_000_000L

    private fun page(title: String) =
        """{"title":"File:$title","imageinfo":[{"width":3000,"height":2000,"thumburl":"https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/$title/500px-$title",
            "descriptionurl":"https://c/x","extmetadata":{"Artist":{"value":"Someone"},"LicenseShortName":{"value":"CC BY 2.0"}}}]}"""

    private fun answer(vararg titles: String) = titles.joinToString(",", """{"query":{"pages":[""", "]}}") { page(it) }

    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url.toString()
        asked += url
        if (offline) throw IOException("offline")
        val places = asked.count { "generator=search" in it }
        val json = if ("generator=search" in url) answer("Place $places.jpg") else answer(*LaPhotos.picks.take(2).map { it.fileTitle }.toTypedArray())
        val body = if ("api.php" in url) json.toResponseBody("application/json".toMediaType()) else "picture".toResponseBody(imageType.toMediaType())
        val code = if (refused && "api.php" in url) 429 else 200
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("-").body(body).build()
    }.build()

    private val codes = listOf("de", "fr", "es", "it", "se", "no", "fi", "pl")
    private val countries = CountryPhotos(codes.associateWith { c -> listOf("One", "Two").map { PhotoPlace("$c $it", listOf("$c $it"), c) } })
    private val photos = repository()

    private fun repository() = CommonsPhotoRepository(app, http, { countries }) { now }

    /** the two hand-picked photos with their small copies */
    private fun load() = runBlocking { photos.known().take(2).mapNotNull { photos.small(it) } }

    private fun refill(liked: Set<String> = emptySet()) = runBlocking { photos.refill(liked) }

    private fun searches() = asked.count { "generator=search" in it }

    /** what Android or the phone's own cleaner does to the cache of a living app */
    private fun clearCache() = app.cacheDir.listFiles().orEmpty().forEach { it.deleteRecursively() }

    @Test fun `the photos are downloaded once`() {
        assertEquals(2, load().size)
        val requests = asked.size
        assertEquals(2, load().size)
        assertEquals(requests, asked.size)
    }

    @Test fun `the small copies outlive a cleared cache`() {
        val before = load()
        clearCache()
        offline = true
        assertEquals(before, load())
        assertTrue(before.all { File(it.path).isFile })
    }

    @Test fun `a big copy is downloaded after the cache was cleared with its folder`() {
        val photo = load().first().photo
        clearCache()
        val path = runBlocking { photos.large(photo) }
        assertNotNull(path)
        assertTrue(File(path!!).isFile)
    }

    @Test fun `small copies that are gone are downloaded again`() {
        val before = load()
        File(before.first().path).parentFile!!.deleteRecursively()
        assertFalse(photos.isHere(before.first()))
        assertEquals(before, load())
        assertTrue(photos.isHere(before.first()))
    }

    @Test fun `a page of the network's sign-in is not kept as a photo`() {
        imageType = "text/html"
        assertTrue(load().isEmpty())
        imageType = "image/jpeg"
        assertEquals(2, load().size)
    }

    @Test fun `without the network there is no big copy`() {
        val photo = load().first().photo
        offline = true
        assertNull(runBlocking { photos.large(photo) })
    }

    // ---- the places, a few at a time

    @Test fun `the list alone downloads no pictures`() {
        assertEquals(2, runBlocking { photos.known() }.size)
        assertTrue(asked.none { "500px" in it })
    }

    @Test fun `each refill asks for the next few places until all are known`() {
        runBlocking { photos.known() }
        assertEquals(2 + CommonsPhotoRepository.PLACES_AT_ONCE, refill().size)
        repeat(LaPlaces.all.size) { refill() }
        assertEquals(LaPlaces.all.size, searches())
        assertEquals(2 + LaPlaces.all.size, refill().size)
    }

    @Test fun `a refusal ends the refill and the place is asked again later`() {
        runBlocking { photos.known() }
        refused = true
        assertEquals(2, refill().size)
        assertEquals(1, searches())
        refused = false
        assertEquals(2 + CommonsPhotoRepository.PLACES_AT_ONCE, refill().size)
    }

    @Test fun `the photos found are there after a restart without the network`() {
        runBlocking { photos.known() }
        val before = refill()
        offline = true
        assertEquals(before, runBlocking { repository().known() })
    }

    @Test fun `after a week the places are asked again and liked photos stay`() {
        runBlocking { photos.known() }
        repeat(LaPlaces.all.size) { refill() }
        now += PhotoPool.MAX_AGE_MS
        repeat(LaPlaces.all.size) { refill(liked = setOf("Place 1.jpg")) }
        val titles = refill().map { it.title }
        assertTrue("Place 1.jpg" in titles)
        assertFalse("Place 2.jpg" in titles)
    }

    // ---- the places of the countries (D-227)

    @Test fun `a country has the photos of its own places`() {
        runBlocking { photos.known() }
        val german = runBlocking { photos.known("de") }
        assertEquals(listOf("de One", "de Two"), german.map { it.caption })
        assertEquals("Los Angeles keeps its own", 2, runBlocking { photos.known() }.size)
        assertEquals("known without asking again", german, asked.size.let { n -> runBlocking { photos.known("de") }.also { assertEquals(n, asked.size) } })
    }

    @Test fun `without the network a new country has no photos and is asked for again later`() {
        offline = true
        assertTrue(runBlocking { photos.known("de") }.isEmpty())
        offline = false
        assertEquals(2, runBlocking { photos.known("de") }.size)
    }

    @Test fun `the countries of long ago leave the list, their liked photos stay`() {
        for (c in codes) {
            now += 1_000
            val list = runBlocking { photos.known(c) }
            runBlocking { photos.refill(setOf("Place 1.jpg"), c); list.forEach { photos.small(it) } }
        }
        val file = File(app.filesDir, "skins/pool.json").readText()
        val pool = PhotoPool.decode(file)
        assertEquals(listOf("Place 1.jpg"), pool.of("de").photos.map { it.title })
        assertTrue(pool.of("fr").photos.isEmpty())
        assertEquals(CommonsPhotoRepository.COUNTRIES_KEPT * 2 + 1, pool.photos.size)
        // back in the first country: one liked photo is not its list
        assertEquals(3, runBlocking { photos.known("de") }.size)
    }
}
