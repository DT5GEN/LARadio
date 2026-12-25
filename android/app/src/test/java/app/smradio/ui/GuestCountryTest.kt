package app.smradio.ui

import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Region
import app.smradio.data.Station
import app.smradio.ui.nav.BackStack
import app.smradio.ui.nav.Destination
import app.smradio.ui.nav.Destination.Guest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A country looked into from the address line: the three countries of the home screen are the listener's alone. */
class GuestCountryTest {
    private val rock = Genre("rock", "Rock", "Рок")
    private val jazz = Genre("jazz", "Jazz", "Джаз")
    private fun station(id: String, region: String, genre: String) = Station(id, id, region = region, genres = listOf(genre))
    private val catalog = Catalog(
        regions = listOf(Region("la", "Los Angeles", "Лос-Анджелес")), genres = listOf(rock, jazz),
        stations = listOf(station("kroq", "la", "rock"), station("nashe", "ru", "rock"), station("fip", "fr", "jazz")),
    )
    private val mine = listOf("ru", "la", "es")
    private val home = BackStack()
    private val inRock = home.open(Destination.Genre("rock"))

    @Test fun `the guest is shown, the three stay the same and in the same order`() {
        val view = RegionView.of(catalog, mine, "la", guest = "fr")
        assertEquals(mine, view.tabs.map { it.id })
        assertEquals("fr", view.regionId)
        assertEquals("Франция", view.guest?.nameRu)
        assertEquals("Франция", view.current?.nameRu)
        assertEquals(listOf("fip"), view.stations.map { it.id })
        assertEquals(listOf("jazz"), view.catalog.genres.map { it.id })
        val after = RegionView.of(catalog, mine, "la")
        assertEquals("home again: the last of the own ones", "la", after.regionId)
        assertEquals(mine, after.tabs.map { it.id })
        assertNull(after.guest)
    }

    @Test fun `one of the three is not a guest`() {
        val view = RegionView.of(catalog, mine, "la", guest = "ru")
        assertNull(view.guest)
        assertEquals("ru", view.regionId)
        assertEquals("an unknown code", "la", RegionView.of(catalog, mine, "la", guest = "zz").regionId)
    }

    @Test fun `the list has the three, then the guest`() {
        val rows = CountryRow.of(catalog, RegionView.of(catalog, mine, "ru", guest = "fr"), "rock")
        assertEquals(mine + "fr", rows.map { it.region.id })
        assertEquals("rock is there", listOf(true, true, false, false), rows.map { it.hasGenre })
        assertEquals(listOf(false, false, false, true), rows.map { it.chosen })
        assertEquals(listOf(false, false, false, true), rows.map { it.guest })
        assertEquals(mine, CountryRow.of(catalog, RegionView.of(catalog, mine, "ru"), "rock").map { it.region.id })
    }

    @Test fun `the guest lies under the open genre and leaves with the way home`() {
        val s = inRock.openGuest("fr")
        assertEquals(listOf(Guest("fr"), Destination.Genre("rock")), s.entries)
        assertEquals("fr", s.guest)
        assertEquals("another guest takes its place", listOf(Guest("se"), Destination.Genre("rock")), s.openGuest("se").entries)
        assertEquals("back: its genres", "fr", s.back().guest)
        assertEquals("and home", home, s.back().back())
        assertNull(s.home().guest)
        assertEquals("an own country chosen", inRock, s.leaveGuest())
        assertEquals("over the settings it stays", "fr", s.open(Destination.Settings).guest)
        assertEquals(home, s.withoutGenres().leaveGuest())
    }

    @Test fun `a turn of the phone keeps the guest`() {
        val s = inRock.openGuest("fr")
        assertEquals(s, BackStack.decode(s.encode()))
    }

    @Test fun `it becomes one of the three only where the listener said`() {
        assertEquals(listOf("ru", "la", "fr"), CountryTabs.add(listOf("ru", "la"), "fr", instead = null))
        assertNull("no room and nothing said", CountryTabs.add(mine, "fr", instead = null))
        assertEquals("in the same place", listOf("ru", "fr", "es"), CountryTabs.add(mine, "fr", instead = "la"))
        assertNull(CountryTabs.add(mine, "fr", instead = "se"))
        assertNull("it is there", CountryTabs.add(mine, "ru", instead = null))
    }

    @Test fun `the search looks at both names`() {
        fun ids(q: String) = AllCountries.find(q).map { it.id }
        assertTrue("all", ids("").size > 50 && ids("").first() == "la")
        assertEquals(listOf("fr"), ids(" франц"))
        assertEquals(listOf("fr"), ids("Franc"))
        assertEquals(emptyList<String>(), ids("ъъъ"))
    }
}
