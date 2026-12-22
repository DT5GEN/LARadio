package app.smradio.playback.rec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The same song recorded more than once (user 06.12): only the most complete take stays — the longest, then the
 * best quality, then a whole one over one saved from the middle; the rest are deleted.
 */
class SongTakesTest {
    private fun take(
        id: String, durationSec: Int, sizeBytes: Long = durationSec * 16_000L, partial: Boolean = false,
        artist: String? = "Kendrick Lamar", title: String = "Not Like Us", kind: String = "song", broken: Boolean = false,
        timeMs: Long = id.removePrefix("r").toLong(), gappy: Boolean = false,
    ) = SongTake(id, artist, title, durationSec, sizeBytes, partial, kind, broken, timeMs, gappy)

    private fun losers(vararg takes: SongTake) = SongTakes.losers(takes.toList(), takes.last().id).toSet()

    @Test fun `the same song is found despite case, dashes and spaces`() =
        assertEquals(SongTakes.key("Kendrick Lamar", "Not Like Us"), SongTakes.key("kendrick  lamar", "Not like us!"))

    @Test fun `an ICY title splits the same way as a saved recording`() =
        assertEquals(SongTakes.key("Kendrick Lamar", "Not Like Us"), SongTakes.keyOfTitle("Kendrick Lamar - Not Like Us"))

    @Test fun `a title without an artist has no key`() = assertNull(SongTakes.keyOfTitle("Запись с 21:05"))

    @Test fun `the longer take stays`() =
        assertEquals(listOf("r1"), SongTakes.losers(listOf(take("r1", 120, partial = true), take("r2", 180)), "r2"))

    @Test fun `a newer shorter take is the one deleted`() =
        assertEquals(listOf("r2"), SongTakes.losers(listOf(take("r1", 180), take("r2", 120, partial = true)), "r2"))

    @Test fun `with the same length the better quality stays`() =
        assertEquals(listOf("r1"), SongTakes.losers(listOf(take("r1", 180, sizeBytes = 180 * 8_000L), take("r2", 182, sizeBytes = 182 * 16_000L)), "r2"))

    @Test fun `with the same length and quality a whole take beats one from the middle`() =
        assertEquals(listOf("r2"), SongTakes.losers(listOf(take("r1", 180), take("r2", 180, partial = true)), "r2"))

    @Test fun `when nothing differs the older take stays`() =
        assertEquals(listOf("r2"), SongTakes.losers(listOf(take("r1", 180), take("r2", 180)), "r2"))

    @Test fun `an unreadable take always goes`() =
        assertEquals(listOf("r1"), SongTakes.losers(listOf(take("r1", 240, broken = true), take("r2", 180)), "r2"))

    @Test fun `with the same length the take without gaps stays, whatever the quality and the age`() {
        assertEquals(setOf("r1"), losers(take("r1", 240, gappy = true), take("r2", 236, sizeBytes = 236 * 8_000L, partial = true)))
        assertEquals(setOf("r2"), losers(take("r1", 240), take("r2", 245, gappy = true)))
    }

    @Test fun `a longer take without gaps stays alone`() =
        assertEquals(setOf("r1"), losers(take("r1", 100, gappy = true), take("r2", 240)))

    @Test fun `a longer take with gaps and a shorter one without them both stay`() {
        assertEquals(emptySet<String>(), losers(take("r1", 240, gappy = true), take("r2", 40, partial = true)))
        assertEquals(emptySet<String>(), losers(take("r1", 40, partial = true), take("r2", 240, gappy = true)))
        assertEquals(emptySet<String>(), losers(take("r1", 240, gappy = true), take("r2", 234)))
    }

    @Test fun `takes with gaps are compared with each other as before`() {
        assertEquals(setOf("r1"), losers(take("r1", 100, gappy = true), take("r2", 240, gappy = true)))
        assertEquals(setOf("r2"), losers(take("r1", 240, gappy = true), take("r2", 240, gappy = true)))
    }

    @Test fun `an unreadable take goes even when the readable one has gaps`() =
        assertEquals(setOf("r1"), losers(take("r1", 240, broken = true), take("r2", 60, gappy = true)))

    @Test fun `of three takes the best with gaps and the best without them stay when the first is longer`() {
        assertEquals(setOf("r2"), losers(take("r1", 240, gappy = true), take("r2", 40), take("r3", 90)))
        assertEquals(setOf("r2"), losers(take("r1", 240, gappy = true), take("r2", 200, gappy = true), take("r3", 90)))
        assertEquals(setOf("r3"), losers(take("r1", 240, gappy = true), take("r2", 90), take("r3", 300, broken = true)))
    }

    @Test fun `of three takes the one without gaps stays alone when none is longer`() =
        assertEquals(setOf("r1", "r3"), losers(take("r1", 240, gappy = true), take("r2", 240), take("r3", 100, gappy = true)))

    @Test fun `a longer take with gaps is not lost to a better one that is lost itself`() =
        assertEquals(setOf("r2"), losers(take("r1", 240, sizeBytes = 240 * 8_000L, gappy = true), take("r2", 236, gappy = true), take("r3", 233)))

    @Test fun `three takes leave one`() =
        assertEquals(setOf("r1", "r3"), SongTakes.losers(listOf(take("r1", 100), take("r2", 200), take("r3", 150)), "r3").toSet())

    @Test fun `other songs are not touched`() {
        val other = take("r3", 60, title = "Euphoria")
        assertTrue("r3" !in SongTakes.losers(listOf(take("r1", 100), take("r2", 200), other), "r2"))
    }

    @Test fun `recordings without an artist and whole broadcasts are never merged`() {
        assertTrue(SongTakes.losers(listOf(take("r1", 100, artist = null), take("r2", 200, artist = null)), "r2").isEmpty())
        assertTrue(SongTakes.losers(listOf(take("r1", 100, kind = "show"), take("r2", 200, kind = "show")), "r2").isEmpty())
    }

    @Test fun `a song already in the library counts as liked`() {
        val library = listOf(take("r1", 100))
        assertTrue(SongTakes.inLibrary(library, "Kendrick Lamar - Not Like Us"))
        assertTrue(!SongTakes.inLibrary(library, "SZA - Saturn"))
    }
}
