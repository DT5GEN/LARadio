package app.smradio.skins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder

/** Photos of a place found by its Wikimedia Commons categories: what is asked, what is taken, what is left out. */
class CommonsSearchTest {
    private val place = PhotoPlace("Пирс Манхэттен-Бич", listOf("Manhattan Beach Pier", "Manhattan Beach, California"))

    private fun page(
        title: String, categories: String = "Manhattan Beach Pier", license: String = "CC BY 2.0",
        width: Int = 3000, height: Int = 2000, date: String = "2012-07-21",
    ) = """{"title":"File:$title","imageinfo":[{"width":$width,"height":$height,
        "thumburl":"https://thumb.wikimedia.org/commons/thumb/a/ab/x.jpg/500px-x.jpg?utm_source=commons","descriptionurl":"https://c/$title",
        "extmetadata":{"Artist":{"value":"<b>Ann</b>"},"LicenseShortName":{"value":"$license"},
        "Categories":{"value":"$categories"},"DateTimeOriginal":{"value":"$date"}}}]}"""

    private fun parse(vararg pages: String, limit: Int = 8) =
        CommonsSearch.parse(pages.joinToString(",", """{"query":{"pages":[""", "]}}"), place, limit)!!

    @Test fun `any of the categories, wide pictures only, in random order`() {
        val url = URLDecoder.decode(CommonsSearch.requestUrl(place, 400), "UTF-8")
        assertTrue(url.contains("""incategory:"Manhattan Beach Pier|Manhattan Beach, California""""))
        assertTrue(url.contains("filemime:image/jpeg filew:>1599"))
        assertTrue(url.contains("gsrsort=random"))
        assertTrue(url.contains("iiurlwidth=400"))
    }

    @Test fun `only quality images of a place, from its category and those inside it`() {
        val url = URLDecoder.decode(CommonsSearch.requestUrl(PhotoPlace("Rhine", listOf("Loreley"), "de", quality = true), 400), "UTF-8")
        assertTrue(url.contains("""gsrsearch=deepcat:"Loreley" incategory:"Quality images" filemime:image/jpeg filew:>1599"""))
        assertFalse("deepcat:" in URLDecoder.decode(CommonsSearch.requestUrl(place, 400), "UTF-8"))
    }

    @Test fun `Monument Valley is a valley, a monument is still left out`() {
        assertEquals(1, parse(page("Monument Valley 01.jpg", categories = "Monument Valley")).size)
        assertEquals(0, parse(page("Valley.jpg", categories = "Monuments in Utah")).size)
    }

    @Test fun `a protected old building is a view, though Commons calls it a heritage monument`() {
        assertEquals(1, parse(page("Castle.jpg", categories = "Cultural heritage monuments in Ukraine with known IDs|Castles")).size)
        assertEquals(0, parse(page("Castle.jpg", categories = "Soviet monuments in Ukraine")).size)
    }

    @Test fun `the inside of a church, small beasts, flags, sport and bunkers are no view`() {
        for (c in listOf("Altars in Alsace", "Organs in Bavaria", "Reliefs in Colmar", "Ducks in Cumbria", "Sheep in Normandy", "Flags in Poland",
            "Footballers of Salzburg", "Beer brands", "Satellite pictures of Asia", "Bunkers in Slovenia", "Wasps", "Frogs of Sweden")) {
            assertEquals(c, 0, parse(page("A.jpg", categories = c)).size)
        }
        assertEquals(1, parse(page("Organ Pipes National Park.jpg", categories = "Views of Namibia")).size)
    }

    @Test fun `a photo carries the place, the author and the license`() {
        val p = parse(page("Pier at noon.jpg")).single()
        assertEquals("Pier at noon.jpg", p.title)
        assertEquals("Пирс Манхэттен-Бич", p.caption)
        assertEquals("Ann", p.author)
        assertEquals("CC BY 2.0", p.license)
        assertFalse(p.evening)
    }

    @Test fun `photos of the evening are marked by their title or categories`() {
        assertTrue(parse(page("Pier at sunset.jpg")).single().evening)
        assertTrue(parse(page("Pier.jpg", categories = "Manhattan Beach Pier|Night in California")).single().evening)
        assertFalse(parse(page("Knight on the pier.jpg")).single().evening)
    }

    @Test fun `licenses that forbid changes are left out`() =
        assertTrue(parse(page("a.jpg", license = "CC BY-ND 2.0"), page("b.jpg", license = "GFDL")).isEmpty())

    @Test fun `upright, narrow and small pictures are left out`() =
        assertTrue(parse(page("a.jpg", width = 2000, height = 3000), page("b.jpg", width = 9000, height = 1500), page("c.jpg", width = 1200, height = 800)).isEmpty())

    @Test fun `old pictures are left out, undated ones stay`() =
        assertEquals(listOf("b.jpg"), parse(page("a.jpg", date = "circa 1921"), page("b.jpg", date = "")).map { it.title })

    @Test fun `people, trademarks and papers are left out`() = assertTrue(
        parse(
            page("Hollywood Sign from the hills.jpg"), page("Volleyball_players.jpg"), page("a.jpg", categories = "People of California"),
            page("Elementary School - panoramio.jpg"), page("b.jpg", categories = "Billboards in California"), page("Trail map.jpg"),
            page("c.jpg", categories = "Files created by the United States Air Force"), page("Neon logo.jpg"),
            page("Veterans Against War at the pier.jpg"), page("Seagull At Point Dume.jpg"),
        ).isEmpty(),
    )

    @Test fun `birds and beasts are known by their Latin names too`() {
        assertTrue(
            parse(
                page("a.jpg", categories = "Larus fuscus barabensis|Burabay Lake"), page("b.jpg", categories = "Burabay Lake|Laridae of Kazakhstan"),
                page("c.jpg", categories = "Burabay National Park|Cervidae looking at viewer"),
            ).isEmpty(),
        )
        assertEquals(1, parse(page("Lake.jpg", categories = "Burabay Lake|Pinaceae in Kazakhstan")).size)
    }

    @Test fun `service categories of Commons do not count against a photo`() = assertEquals(
        1,
        parse(page("Pier.jpg", categories = "Photographs by Ann|Files with coordinates missing SDC location of creation|Self-published work|Images from Wiki Loves Monuments 2018|Taken with Canon")).size,
    )

    @Test fun `no more than asked for`() = assertEquals(2, parse(page("a.jpg"), page("b.jpg"), page("c.jpg"), limit = 2).size)

    @Test fun `nothing found is an answer, an error is not`() {
        assertEquals(emptyList<HeaderPhoto>(), CommonsSearch.parse("""{"batchcomplete":true}""", place))
        assertNull(CommonsSearch.parse("""{"error":{"code":"ratelimited"}}""", place))
        assertNull(CommonsSearch.parse("<html>", place))
        assertNull(CommonsSearch.parse("You are making too many requests", place))
    }

    @Test fun `the places are many and each has its own key`() {
        assertTrue(LaPlaces.all.size >= 30)
        assertEquals(LaPlaces.all.size, LaPlaces.all.map { it.key }.toSet().size)
    }

    @Test fun `a big copy comes from the new thumbnail address too`() = assertEquals(
        "https://thumb.wikimedia.org/commons/thumb/a/ab/x.jpg/1280px-x.jpg?utm_source=commons",
        CommonsPhotos.sizedUrl(parse(page("a.jpg")).single().imageUrl, 1280),
    )
}
