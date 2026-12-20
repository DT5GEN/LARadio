package app.smradio.ui

import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Region
import app.smradio.data.Station
import org.junit.Assert.assertEquals
import org.junit.Test

/** The country tabs and the stations of the chosen one: everything below the tabs works on that country only. */
class RegionViewTest {
    private val la = Region("la", "Los Angeles", "Лос-Анджелес")
    private val es = Region("es", "Spain", "Испания")
    private val catalog = Catalog(
        regions = listOf(la, es),
        genres = listOf(Genre("hiphop", "Hip-Hop", "Хип-хоп"), Genre("rock", "Rock", "Рок"), Genre("jazz", "Jazz", "Джаз")),
        stations = listOf(
            Station("kpwr", "POWER 106", region = "la", genres = listOf("hiphop")),
            Station("kroq", "KROQ", region = "la", genres = listOf("rock")),
            Station("los40", "LOS40", region = "es", genres = listOf("rock")),
        ),
    )

    @Test fun `tabs keep the order the listener picked`() {
        val view = RegionView.of(catalog, listOf("es", "la"), "la")
        assertEquals(listOf("es", "la"), view.tabs.map { it.id })
        assertEquals("la", view.regionId)
    }

    @Test fun `a picked country missing from the catalog still gets a tab`() {
        val view = RegionView.of(catalog, listOf("la", "se"), "se")
        assertEquals(listOf("la", "se"), view.tabs.map { it.id })
        assertEquals("Швеция", view.tabs[1].nameRu)
        assertEquals("se", view.regionId)
        assertEquals(emptyList<Station>(), view.stations)
    }

    @Test fun `an unknown code gives no tab`() =
        assertEquals(listOf("la"), RegionView.of(catalog, listOf("zz", "la"), "la").tabs.map { it.id })

    @Test fun `no usable tab falls back to the first catalog region`() {
        val view = RegionView.of(catalog, emptyList(), "es")
        assertEquals(listOf("la"), view.tabs.map { it.id })
        assertEquals("la", view.regionId)
    }

    @Test fun `a saved country that is no longer a tab gives the first tab`() =
        assertEquals("es", RegionView.of(catalog, listOf("es"), "la").regionId)

    @Test fun `with nothing at all the region is Los Angeles`() {
        val view = RegionView.of(Catalog(), emptyList(), "es")
        assertEquals(emptyList<Region>(), view.tabs)
        assertEquals("la", view.regionId)
    }

    @Test fun `only the stations and genres of the chosen country`() {
        val view = RegionView.of(catalog, listOf("la", "es"), "la")
        assertEquals(listOf("kpwr", "kroq"), view.stations.map { it.id })
        assertEquals(listOf("hiphop", "rock"), view.catalog.genres.map { it.id })
        assertEquals(view.stations, view.catalog.stations)
        assertEquals(catalog.regions, view.catalog.regions)
    }
}
