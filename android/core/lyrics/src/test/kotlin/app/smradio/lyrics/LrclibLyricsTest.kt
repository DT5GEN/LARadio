package app.smradio.lyrics

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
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
import java.io.File
import java.io.IOException
import java.nio.file.Files

/**
 * The LRCLIB client with the network replaced by canned answers: which requests it makes, what it keeps in the
 * phone's cache and when it asks again.
 */
class LrclibLyricsTest {
    private val dir = File(Files.createTempDirectory("lrclib").toFile(), "lyrics")
    private val asked = mutableListOf<HttpUrl>()
    private val agents = mutableListOf<String?>()
    private val answers = ArrayDeque<Pair<Int, String>>()
    private var clock = 1_000_000_000L

    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        asked += request.url
        agents += request.header("User-Agent")
        val (code, body) = answers.removeFirstOrNull() ?: error("no answer left for ${request.url}")
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("HTTP $code")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()

    private val lyrics = LrclibLyrics(http, dir, now = { clock })

    private val record = """{"id":1,"trackName":"Umbrella","artistName":"Rihanna","duration":275.0,"instrumental":false,
        "plainLyrics":"You have my heart","syncedLyrics":"[00:20.00]You have my heart"}"""
    private val umbrella = Song("Rihanna", "Umbrella", 275)

    private fun answer(code: Int, body: String = "") = answers.addLast(code to body)
    private fun find(song: Song) = runBlocking { lyrics.find(song) }
    private fun assertFails(block: () -> Unit) {
        try { block(); fail("an error was expected") } catch (_: IOException) { }
    }

    @Test fun `the exact match is asked with artist, title and length`() {
        answer(200, record)
        val found = find(umbrella)
        assertEquals("You have my heart", found?.lines?.single()?.text)
        val url = asked.single()
        assertEquals(listOf("api", "get"), url.pathSegments)
        assertEquals("Rihanna", url.queryParameter("artist_name"))
        assertEquals("Umbrella", url.queryParameter("track_name"))
        assertEquals("275", url.queryParameter("duration"))
    }

    @Test fun `the client names itself as LRCLIB asks`() {
        answer(200, record)
        find(umbrella)
        assertTrue(agents.single().orEmpty().startsWith("SantaMonicaRadio/"))
    }

    @Test fun `an unknown or impossible length is not sent`() {
        answer(200, record)
        answer(200, record)
        find(Song("Rihanna", "Umbrella"))
        find(Song("Rihanna", "Umbrella", 7200))
        assertTrue(asked.all { it.queryParameter("duration") == null })
    }

    @Test fun `found lyrics are kept on the phone and not asked again`() {
        answer(200, record)
        find(umbrella)
        val again = find(umbrella)
        assertEquals(1, asked.size)
        assertEquals("You have my heart", again?.plain)
    }

    @Test fun `what is on the phone is known without a request, for the right length only`() = runBlocking {
        assertNull(lyrics.known(umbrella))
        answer(200, record)
        find(Song("Rihanna", "Umbrella"))
        assertEquals("You have my heart", lyrics.known(umbrella)?.lines?.single()?.text)
        assertEquals("You have my heart", lyrics.known(Song("Rihanna", "Umbrella"))?.lines?.single()?.text)
        assertNull(lyrics.known(umbrella.copy(durationSec = 90)))
        assertEquals(1, asked.size)
    }

    @Test fun `the same song in another case is the same cache entry`() {
        answer(200, record)
        find(umbrella)
        find(Song("RIHANNA", "umbrella", 275))
        assertEquals(1, asked.size)
    }

    @Test fun `without an exact match the search is used and its answer kept`() {
        answer(404)
        answer(200, "[$record]")
        assertEquals("You have my heart", find(umbrella)?.plain)
        val search = asked[1]
        assertEquals(listOf("api", "search"), search.pathSegments)
        assertEquals("Umbrella", search.queryParameter("track_name"))
        assertEquals("Rihanna", search.queryParameter("artist_name"))

        assertEquals("You have my heart", find(umbrella)?.plain)
        assertEquals(2, asked.size)
    }

    @Test fun `an exact answer without lyrics falls back to the search`() {
        answer(200, "{}")
        answer(200, "[$record]")
        assertEquals("You have my heart", find(umbrella)?.plain)
        assertEquals(2, asked.size)
    }

    @Test fun `a song that is not in the database is asked again only after a day`() {
        answer(404)
        answer(200, "[]")
        assertNull(find(umbrella))

        clock = File(dir, dir.list()!!.single()).lastModified() + 23 * HOUR
        assertNull(find(umbrella))
        assertEquals(2, asked.size)

        clock += 2 * HOUR
        answer(200, record)
        assertEquals("You have my heart", find(umbrella)?.plain)
        assertEquals(3, asked.size)
    }

    @Test fun `a server error is an error, not a missing song`() {
        answer(500)
        assertFails { find(umbrella) }
        answer(404)
        answer(503)
        assertFails { find(umbrella) }
        assertTrue(dir.list().isNullOrEmpty())
    }

    @Test fun `the free search sends the trimmed query and returns every hit`() {
        answer(200, "[$record]")
        val hits = runBlocking { lyrics.search("  umbrella rihanna ") }
        assertEquals("umbrella rihanna", asked.single().queryParameter("q"))
        assertEquals(listOf(Song("Rihanna", "Umbrella", 275)), hits.map { it.song })
    }

    @Test fun `the free search is not kept on the phone`() {
        answer(200, "[$record]")
        answer(200, "[$record]")
        runBlocking { lyrics.search("umbrella"); lyrics.search("umbrella") }
        assertEquals(2, asked.size)
    }

    @Test fun `a failed free search is an error`() {
        answer(429)
        assertFails { runBlocking { lyrics.search("umbrella") } }
    }

    private companion object {
        const val HOUR = 3_600_000L
    }

    private val radio = Song("Rihanna", "Umbrella")

    @Test fun `a text found for the radio serves the recording of the same length without a network`() {
        answer(200, record)
        find(radio)
        assertEquals("You have my heart", find(Song("Rihanna", "Umbrella", 273))?.lines?.single()?.text)
        assertEquals(1, asked.size)
    }

    @Test fun `a text found for a recording serves the radio`() {
        answer(200, record)
        find(umbrella)
        assertEquals("You have my heart", find(radio)?.plain)
        assertEquals(1, asked.size)
    }

    @Test fun `another length is asked, and the kept text is the last resort`() {
        answer(200, record)
        find(radio)
        answer(500)
        assertEquals("You have my heart", find(Song("Rihanna", "Umbrella", 200))?.plain)
        assertEquals(2, asked.size)
    }

    @Test fun `only the newest texts are kept`() {
        val few = LrclibLyrics(http, dir, now = { clock }, keep = 10)
        for (i in 1..15) {
            answer(200, record)
            runBlocking { few.find(Song("Artist", "Song $i")) }
            dir.listFiles()!!.filter { it.lastModified() > 1_000_000 }.forEach { it.setLastModified(i * 1_000L) }
        }
        assertTrue("${dir.listFiles()!!.size}", dir.listFiles()!!.size in 9..10)
        val before = asked.size
        runBlocking { few.find(Song("Artist", "Song 15")) }
        assertEquals("the newest is still there", before, asked.size)
    }
}
