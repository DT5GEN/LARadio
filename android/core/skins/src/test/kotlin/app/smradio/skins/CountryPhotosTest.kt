package app.smradio.skins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CountryPhotosTest {
    private val photos = CountryPhotos.decode("""{"de": [{"name": "Rhine", "categories": ["Loreley", "Rhine"]}, {"name": "Bastei", "quality": "Bastei"}], "xx": []}""")

    @Test fun `the places of a country are read from the data`() {
        assertEquals(listOf(PhotoPlace("Rhine", listOf("Loreley", "Rhine"), "de"), PhotoPlace("Bastei", listOf("Bastei"), "de", quality = true)), photos.of("de"))
        assertEquals("de/Loreley", photos.of("de").first().key)
        assertTrue(photos.has("de"))
    }

    @Test fun `Los Angeles has its own list and its keys stay as they were kept before`() {
        assertEquals(LaPlaces.all, photos.of("la"))
        assertEquals("Leo Carrillo State Park", photos.of("la").first().key)
        assertTrue(photos.has("la"))
    }

    @Test fun `a country without places is known as such`() {
        assertFalse(photos.has("xx"))
        assertFalse(photos.has("zz"))
        assertTrue(photos.of("zz").isEmpty())
    }

    @Test fun `spoilt data leaves Los Angeles`() = assertEquals(setOf("la"), CountryPhotos.decode("{oops").countries)

    // ---- the list on the phone does not grow without end

    private fun photo(title: String) = HeaderPhoto(title, "c", "u-$title", "p", "a", "CC0")
    private fun PhotoPool.plus(country: String, now: Long) = with("$country/Place", now, listOf(photo("$country-1"), photo("$country-2")))

    @Test fun `only the last countries are kept, liked photos stay`() {
        val pool = listOf("de", "fr", "es", "it").foldIndexed(PhotoPool().with("Leo Carrillo State Park", 0, listOf(photo("la-1")))) { i, p, c -> p.plus(c, i + 1L) }
        val kept = pool.keepCountries(now = "de", count = 2, liked = setOf("fr-2"))
        assertEquals(listOf("la-1", "de-1", "de-2", "fr-2", "it-1", "it-2"), kept.photos.map { it.title })
    }

    @Test fun `the photos of one country come alone`() {
        val pool = PhotoPool().plus("de", 1).plus("fr", 2).with("picks", 3, listOf(photo("la-1")))
        assertEquals(listOf("de-1", "de-2"), pool.of("de").photos.map { it.title })
        assertEquals(listOf("la-1"), pool.of("la").photos.map { it.title })
    }
}
