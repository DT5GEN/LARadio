package app.smradio.skins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The photos of all places together: which places to ask next, what stays when a place is asked again. */
class PhotoPoolTest {
    private val week = PhotoPool.MAX_AGE_MS

    private fun photo(title: String, evening: Boolean = false) = HeaderPhoto(title, "c", "u/$title", "p", "a", "CC0", evening)

    @Test fun `places never asked come first, then the oldest`() {
        val pool = PhotoPool().with("a", 100, listOf(photo("1"))).with("b", 50, listOf(photo("2")))
        assertEquals(listOf("c", "b", "a"), pool.due(listOf("a", "b", "c"), now = week + 200, count = 5))
        assertEquals(listOf("c", "b"), pool.due(listOf("a", "b", "c"), now = week + 200, count = 2))
    }

    @Test fun `a place asked this week is not asked again`() =
        assertEquals(emptyList<String>(), PhotoPool().with("a", 100, emptyList()).due(listOf("a"), now = 200, count = 5))

    @Test fun `a clock set back does not stop the updates`() =
        assertEquals(listOf("a"), PhotoPool().with("a", 10_000, emptyList()).due(listOf("a"), now = 5, count = 5))

    @Test fun `new photos of a place replace the old ones, liked photos stay`() {
        val pool = PhotoPool().with("a", 0, listOf(photo("1"), photo("2"))).with("a", 1, listOf(photo("3")), liked = setOf("2"))
        assertEquals(setOf("2", "3"), pool.photos.map { it.title }.toSet())
    }

    @Test fun `an answer without photos keeps the old ones`() =
        assertEquals(listOf("1"), PhotoPool().with("a", 0, listOf(photo("1"))).with("a", 1, emptyList()).photos.map { it.title })

    @Test fun `the same file of two places is there once`() =
        assertEquals(1, PhotoPool().with("a", 0, listOf(photo("Big_Pier.jpg"))).with("b", 0, listOf(photo("Big Pier.jpg"))).photos.size)

    @Test fun `places no longer in the list are dropped`() =
        assertEquals(listOf("1"), PhotoPool().with("a", 0, listOf(photo("1"))).with("b", 0, listOf(photo("2"))).only(listOf("a")).photos.map { it.title })

    @Test fun `the saved pool comes back the same`() {
        val pool = PhotoPool().with("a", 7, listOf(photo("1", evening = true), photo("2"))).with("b", 9, emptyList())
        assertEquals(pool, PhotoPool.decode(pool.encode()))
    }

    @Test fun `a broken file is an empty pool`() = assertTrue(PhotoPool.decode("{oops").photos.isEmpty())
}
