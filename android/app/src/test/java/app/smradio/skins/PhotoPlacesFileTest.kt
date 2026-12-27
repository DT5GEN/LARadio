package app.smradio.skins

import androidx.test.core.app.ApplicationProvider
import app.smradio.R
import app.smradio.data.COUNTRIES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** assets/photo-places.json: a mistake in it would leave every country with the photos of Los Angeles, without a word. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru")
class PhotoPlacesFileTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val photos = CountryPhotos.decode(context.assets.open("photo-places.json").bufferedReader().use { it.readText() })
    private val others = photos.countries - LOS_ANGELES

    @Test fun `there are places for the countries whose photos were looked at, and for no others`() {
        val known = COUNTRIES.map { it.code.lowercase() }.toSet()
        assertEquals(emptySet<String>(), others - known)
        assertTrue("only ${others.size}", others.size >= 25)
    }

    @Test fun `a country has four to six places with their categories`() = others.forEach { c ->
        val places = photos.of(c)
        assertTrue("$c: ${places.size}", places.size in 4..6)
        assertEquals(c, places.size, places.map { it.key }.toSet().size)
        assertEquals(c, places.size, places.map { it.caption }.toSet().size)
        places.forEach { assertTrue(it.caption, it.categories.isNotEmpty() && it.categories.none { k -> k.isBlank() || '"' in k || '|' in k }) }
    }

    @Test fun `every place has a Russian name`() {
        val names = context.getString(R.string.photo_captions).split('|').map { it.substringBefore('=') }
        assertEquals("a name is written once", names.size, names.toSet().size)
        assertEquals(emptyList<String>(), others.flatMap { photos.of(it) }.map { it.caption }.filter { it !in names })
    }
}
