package app.smradio.data

import app.smradio.ui.RegionView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.URI

/** The rule of a country works for its stations also when the country is only a guest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class GuestRulesTest {
    private fun station(id: String, region: String) = Station(id, id, region = region, genres = listOf("rock"), streams = listOf(Stream("https://$id.example/live")))
    private val catalog = Catalog(
        regions = listOf(Region("la", "Los Angeles", "Лос-Анджелес")), genres = listOf(Genre("rock", "Rock", "Рок")),
        stations = listOf(station("kroq", "la"), station("nashe", "ru"), station("fip", "fr"), station("nova", "fr")),
    )
    private lateinit var router: ProxyRouter

    @Before fun setUp() {
        router = ProxyRouter(RuntimeEnvironment.getApplication())
        router.indexStations(catalog)
    }

    /** Which of the stations on the screen are under the rule. */
    private fun ruled(view: RegionView) = view.stations.associate { it.id to router.isLocked(URI(it.streams[0].url).host) }

    @Test fun `a guest is under the rule of its country exactly as when it is one of the three`() {
        val guest = RegionView.of(catalog, listOf("ru", "la"), "ru", guest = "fr")
        val own = RegionView.of(catalog, listOf("ru", "fr"), "fr")
        assertEquals("fr", guest.guest?.id)
        assertTrue("no rule yet", ruled(guest).values.none { it })
        router.setLocked("fr", true)
        assertEquals(mapOf("fip" to true, "nova" to true), ruled(guest))
        assertEquals(ruled(own), ruled(guest))
        assertFalse("the others keep theirs", ruled(RegionView.of(catalog, listOf("ru", "la"), "ru")).values.any { it })
        router.setLocked("fr", false)
        assertTrue(ruled(guest).values.none { it })
    }
}
