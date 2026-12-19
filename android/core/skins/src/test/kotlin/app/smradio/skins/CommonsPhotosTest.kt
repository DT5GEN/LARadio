package app.smradio.skins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Free photos of Los Angeles from Wikimedia Commons: who took them, under which license, where the small copy is. */
class CommonsPhotosTest {
    private val picks = listOf(
        PhotoPick("Santa_Monica_Ferris_Wheel.jpg", "Колесо на пирсе"),
        PhotoPick("Sunset_in_santa_monica.jpg", "Закат в Санта-Монике"),
        PhotoPick("Gfdl_only.jpg", "Только GFDL"),
        PhotoPick("No_derivatives.jpg", "Без изменений"),
        PhotoPick("Gone.jpg", "Удалено"),
    )

    // formatversion=2: pages is a list, titles come back with spaces
    private val answer = """
        {"batchcomplete":true,"query":{"normalized":[{"fromencoded":false,"from":"File:Santa_Monica_Ferris_Wheel.jpg","to":"File:Santa Monica Ferris Wheel.jpg"}],
        "pages":[
          {"pageid":1,"ns":6,"title":"File:Santa Monica Ferris Wheel.jpg","imageinfo":[{
            "thumburl":"https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Santa_Monica_Ferris_Wheel.jpg/320px-Santa_Monica_Ferris_Wheel.jpg",
            "url":"https://upload.wikimedia.org/wikipedia/commons/a/ab/Santa_Monica_Ferris_Wheel.jpg",
            "descriptionurl":"https://commons.wikimedia.org/wiki/File:Santa_Monica_Ferris_Wheel.jpg",
            "extmetadata":{"Artist":{"value":"<a href=\"//commons.wikimedia.org/wiki/User:Dwaynewilbert\" title=\"User:Dwaynewilbert\">Dwaynewilbert</a>"},
                           "LicenseShortName":{"value":"CC BY-SA 4.0"}}}]},
          {"pageid":2,"ns":6,"title":"File:Sunset in santa monica.jpg","imageinfo":[{
            "thumburl":"https://upload.wikimedia.org/x/320px-Sunset.jpg","descriptionurl":"https://commons.wikimedia.org/wiki/File:Sunset_in_santa_monica.jpg",
            "extmetadata":{"Artist":{"value":"<a href=\"https://www.flickr.com/people/x\">brian pink</a> from The OC., USA"},"LicenseShortName":{"value":"CC BY 2.0"}}}]},
          {"pageid":3,"ns":6,"title":"File:Gfdl only.jpg","imageinfo":[{"thumburl":"https://u/g.jpg","descriptionurl":"https://c/g",
            "extmetadata":{"Artist":{"value":"Someone"},"LicenseShortName":{"value":"GFDL"}}}]},
          {"pageid":4,"ns":6,"title":"File:No derivatives.jpg","imageinfo":[{"thumburl":"https://u/n.jpg","descriptionurl":"https://c/n",
            "extmetadata":{"Artist":{"value":"Someone"},"LicenseShortName":{"value":"CC BY-ND 2.0"}}}]},
          {"ns":6,"title":"File:Gone.jpg","missing":true}
        ]}}
    """.trimIndent()

    private val photos = CommonsPhotos.parse(answer, picks)!!

    @Test fun `free photos are kept with their caption`() =
        assertEquals(listOf("Колесо на пирсе", "Закат в Санта-Монике"), photos.map { it.caption })

    @Test fun `the author is plain text without links`() {
        assertEquals("Dwaynewilbert", photos[0].author)
        assertEquals("brian pink from The OC., USA", photos[1].author)
    }

    @Test fun `license, small copy and page come from commons`() {
        assertEquals("CC BY-SA 4.0", photos[0].license)
        assertTrue(photos[0].imageUrl.contains("320px-"))
        assertEquals("https://commons.wikimedia.org/wiki/File:Santa_Monica_Ferris_Wheel.jpg", photos[0].pageUrl)
    }

    @Test fun `only licenses that allow changes and reuse are taken`() {
        assertTrue(PhotoLicense.allowed("CC BY-SA 3.0"))
        assertTrue(PhotoLicense.allowed("CC0"))
        assertTrue(PhotoLicense.allowed("Public domain"))
        assertTrue(!PhotoLicense.allowed("CC BY-NC 2.0"))
        assertTrue(!PhotoLicense.allowed("CC BY-ND 2.0"))
        assertTrue(!PhotoLicense.allowed("GFDL"))
        assertTrue(!PhotoLicense.allowed(""))
    }

    @Test fun `the request asks for small copies of all picks at once`() {
        val url = CommonsPhotos.requestUrl(picks.take(2), widthPx = 320)
        assertTrue(url.startsWith("https://commons.wikimedia.org/w/api.php?"))
        assertTrue(url.contains("titles=File%3ASanta_Monica_Ferris_Wheel.jpg%7CFile%3ASunset_in_santa_monica.jpg"))
        assertTrue(url.contains("iiurlwidth=320"))
        assertTrue(url.contains("formatversion=2"))
    }

    @Test fun `a broken answer is no answer`() = assertEquals(null, CommonsPhotos.parse("<html>", picks))

    @Test fun `the list of places has photos to ask for`() = assertTrue(LaPhotos.picks.size >= 10)

    @Test fun `a sunset is a photo of the evening`() = assertEquals(listOf(false, true), photos.map { it.evening })

    @Test fun `an error instead of an answer is told from no photos`() =
        assertEquals(null, CommonsPhotos.parse("""{"error":{"code":"ratelimited"}}""", picks))

    @Test fun `credits name the place, author and license`() =
        assertEquals("Колесо на пирсе — Dwaynewilbert, CC BY-SA 4.0", PhotoCredits.line(photos[0]))

    @Test fun `a bigger copy of a photo is asked from the same thumbnail address`() =
        assertEquals(
            "https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Santa_Monica_Ferris_Wheel.jpg/1280px-Santa_Monica_Ferris_Wheel.jpg",
            CommonsPhotos.sizedUrl(photos[0].imageUrl, 1280),
        )

    @Test fun `an address that is not a thumbnail stays as it is`() =
        assertEquals("https://upload.wikimedia.org/x/full.jpg", CommonsPhotos.sizedUrl("https://upload.wikimedia.org/x/full.jpg", 1280))
}
