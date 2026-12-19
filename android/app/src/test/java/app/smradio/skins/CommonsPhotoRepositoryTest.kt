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
 * The header photos on the phone with the network replaced by a script. The system may clear the cache together with
 * its folder while the app lives (the phone's log of 19.12): the photos must come back without a restart.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CommonsPhotoRepositoryTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private var offline = false
    private var imageType = "image/jpeg"

    private val list = LaPhotos.picks.take(2).joinToString(",", """{"query":{"pages":[""", "]}}") { p ->
        """{"title":"File:${p.fileTitle}","imageinfo":[{"thumburl":"https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/${p.fileTitle}/400px-${p.fileTitle}",
            "descriptionurl":"https://c/x","extmetadata":{"Artist":{"value":"Someone"},"LicenseShortName":{"value":"CC BY 2.0"}}}]}"""
    }

    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url.toString()
        asked += url
        if (offline) throw IOException("offline")
        val body = if ("api.php" in url) list.toResponseBody("application/json".toMediaType()) else "picture".toResponseBody(imageType.toMediaType())
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body).build()
    }.build()

    private val photos = CommonsPhotoRepository(app, http)

    private fun load() = runBlocking { photos.load() }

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
}
