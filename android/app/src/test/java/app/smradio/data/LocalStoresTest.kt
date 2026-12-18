package app.smradio.data

import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The listener's own stations and the results of the station checks, kept in filesDir. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LocalStoresTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test fun `own stations are there after a restart`() {
        val stations = listOf(Station(id = "u1", name = "Моя", streams = listOf(Stream("http://a"))), Station(id = "u2", name = "Вторая"))
        UserStationStore(context).save(stations)
        assertEquals(stations, UserStationStore(context).load())
    }

    @Test fun `no file or a broken one means no own stations`() {
        assertTrue(UserStationStore(context).load().isEmpty())
        File(context.filesDir, "user-stations.json").writeText("[{\"id\":")
        assertTrue(UserStationStore(context).load().isEmpty())
    }

    @Test fun `the station checks are there after a restart`() {
        val health = mapOf("a" to Health(fails = 2, checkedAt = 5, note = "HTTP 404"), "b" to Health())
        HealthStore(context).save(health)
        assertEquals(health, HealthStore(context).load())
        assertTrue(HealthStore(context).load().getValue("a").dead)
    }

    @Test fun `a broken file of checks reads as none`() {
        File(context.filesDir, "station-health.json").writeText("{")
        assertTrue(HealthStore(context).load().isEmpty())
    }

    @Test fun `playlists of the three kinds give names and addresses`() {
        assertEquals(listOf("One" to "http://1", "" to "http://2"), PlaylistParser.parse("\uFEFF#EXTM3U\n#EXTINF:-1,One\nhttp://1\n\nhttp://2\n"))
        assertEquals(listOf("A" to "http://a", "" to "http://b"), PlaylistParser.parse("[playlist]\nFile2=http://b\nFile1=http://a\nTitle1=A\n"))
        assertEquals(
            listOf("R&B" to "http://x?a=1&b=2"),
            PlaylistParser.parse("<playlist><trackList><track><title>R&amp;B</title><location>http://x?a=1&amp;b=2</location></track></trackList></playlist>"),
        )
    }
}
