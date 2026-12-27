package app.smradio.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.smradio.playback.StationLink
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The station of a link is found by its id in the lists of the app and of the net (D-228). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SharedStationsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val asked = mutableListOf<String>()
    private var offline = false
    /** answers by a part of the address */
    private var list = "[]"
    private var search = "[]"

    private fun rb(uuid: String, name: String) =
        """{"stationuuid":"$uuid","name":"$name","url":"https://s/$uuid.mp3","url_resolved":"https://s/$uuid.mp3","codec":"MP3","bitrate":128,"lastcheckok":1,"tags":"rock"}"""

    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url.toString()
        asked += url
        if (offline) throw IOException("offline")
        val json = when {
            "/servers" in url -> """[{"name":"de1.api.radio-browser.info"}]"""
            "bycountrycodeexact" in url -> list
            "/search" in url -> search
            else -> "{}"
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("-").body(json.toResponseBody("application/json".toMediaType())).build()
    }.build()

    private val catalog = CatalogRepository(app, http)
    private val shared = SharedStations(catalog)
    private val link = StationLink.of("rb-de-0123abcd", "de", "Radio Eins & Co")!!
    private fun find(l: StationLink = link) = runBlocking { shared.find(l) }

    @Test fun `a station of the bundled catalog is known without the network`() {
        assertEquals("KCRW", shared.known(StationLink.of("kcrw", "la", "x")!!)?.name?.take(4))
        assertTrue(asked.isEmpty())
    }

    @Test fun `a renamed one is found in the list of its country`() {
        list = "[${rb("0123abcd-1111", "Radio Zwei")}]"
        assertEquals("Radio Zwei", find()?.name)
    }

    @Test fun `it is found by its name and checked by its number, without the long list of the country`() {
        search = "[${rb("77777777-1", "Radio Eins")},${rb("0123abcd-2222", "Radio Eins Two")}]"
        val found = find()!!
        assertEquals("rb-de-0123abcd", found.id)
        assertEquals("https://s/0123abcd-2222.mp3", found.streams.single().url)
        val url = asked.single { "/search" in it }
        assertTrue(url, "name=Radio%20Eins%20%26%20Co&" in url && "countrycode=DE" in url)
        assertEquals("one request, the servers are not asked for", 1, asked.size)
        assertNull("not in the app before a button", shared.known(link))
    }

    @Test fun `another station of the same name is not it`() {
        list = "[${rb("99999999-1", "Other")}]"
        search = "[${rb("77777777-1", "Radio Eins")}]"
        assertNull(find())
    }

    @Test fun `without the network it is an error, not a missing station`() {
        offline = true
        for (l in listOf(link, StationLink.of("rb-gone", "la", "Gone")!!, StationLink.of("rb-de-0123abcd", "de", "")!!)) {
            try { find(l); fail("$l") } catch (_: UserError) { }
        }
    }

    @Test fun `a kept station lives through a restart, and gives way to the list of its country`() {
        search = "[${rb("0123abcd-2222", "Radio Eins")}]"
        list = "[${rb("99999999-1", "Other")}]"
        val found = find()!!
        runBlocking { shared.keep(found); shared.keep(found) }
        assertEquals(1, catalog.full.stations.count { it.id == found.id })
        val again = CatalogRepository(app, http)
        assertEquals(found, again.full.stations.single { it.id == found.id })
        list = "[${rb("0123abcd-2222", "Newer name")}]"
        runBlocking { again.syncCountry("de") }
        assertEquals("Newer name", again.full.stations.single { it.id == found.id }.name)
    }
}
