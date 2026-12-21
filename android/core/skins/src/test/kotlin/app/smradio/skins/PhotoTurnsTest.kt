package app.smradio.skins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** Which photos come next: at random, none twice until all were shown, liked ones now and then, evenings at evening. */
class PhotoTurnsTest {
    private fun photo(i: Int, evening: Boolean = false, caption: String = "c$i") = HeaderPhoto("t$i", caption, "u$i", "p", "a", "CC0", evening)

    private val pool = (0 until 30).map { photo(it) }
    private val random = Random(1)

    private fun next(
        last: PhotoTurn?, from: List<HeaderPhoto> = pool, count: Int = 3, evening: Boolean = false, liked: Set<String> = emptySet(),
    ) = PhotoTurns.next(from, count, last, nowMs = 0, evening = evening, liked = liked, random = random)

    private fun turns(n: Int, from: List<HeaderPhoto> = pool, evening: Boolean = false, liked: Set<String> = emptySet()): List<PhotoTurn> =
        generateSequence(next(null, from, evening = evening, liked = liked)) { next(it, from, evening = evening, liked = liked) }.take(n).toList()

    @Test fun `no photo comes twice until all were shown`() =
        assertEquals(30, turns(10).flatMap { it.titles }.toSet().size)

    @Test fun `the second round shows them all again`() =
        assertEquals(30, turns(20).drop(10).flatMap { it.titles }.toSet().size)

    @Test fun `the end of a round is filled from the next one without doubles`() {
        for (turn in turns(40, pool.take(8))) assertEquals(3, turn.titles.toSet().size)
    }

    @Test fun `the order is not the order of the list`() =
        assertTrue(turns(10).flatMap { it.titles } != pool.map { it.title })

    @Test fun `three photos show three places when there is a choice`() {
        val places = (0 until 30).map { photo(it, caption = "place ${it / 6}") }
        val captions = places.associate { it.title to it.caption }
        for (turn in turns(6, places)) assertEquals(3, turn.titles.map { captions[it] }.toSet().size)
    }

    @Test fun `every other time one of the photos is a liked one`() {
        val liked = setOf("t1", "t2")
        val with = turns(8, liked = liked).drop(2).map { t -> t.titles.any { it in liked } }
        assertTrue(with.filterIndexed { i, _ -> i % 2 == 1 }.all { it })
    }

    @Test fun `in the evening most photos are of the evening`() {
        val mixed = (0 until 30).map { photo(it, evening = it < 8) }
        for (turn in turns(4, mixed, evening = true)) assertEquals(2, turn.titles.count { it.drop(1).toInt() < 8 })
    }

    @Test fun `in the daytime the evening photos wait while there are others`() {
        val mixed = (0 until 30).map { photo(it, evening = it < 9) }
        assertTrue(turns(7, mixed).flatMap { it.titles }.none { it.drop(1).toInt() < 9 })
    }

    @Test fun `fewer photos than places shows them all`() = assertEquals(setOf("t0", "t1"), next(null, pool.take(2)).titles.toSet())

    @Test fun `no photos shows nothing`() = assertTrue(next(null, emptyList()).titles.isEmpty())

    @Test fun `a turn lasts its time, a clock set back ends it`() {
        val turn = PhotoTurn(1, atMs = 1000, titles = listOf("a"), seen = setOf("a"))
        assertFalse(turn.isOver(now = 1500, periodMs = 1000))
        assertTrue(turn.isOver(now = 2000, periodMs = 1000))
        assertTrue(turn.isOver(now = 10, periodMs = 1000))
    }

    @Test fun `evening is from six to six`() {
        assertTrue(PhotoTurns.isEvening(18) && PhotoTurns.isEvening(23) && PhotoTurns.isEvening(5))
        assertFalse(PhotoTurns.isEvening(6) || PhotoTurns.isEvening(17))
    }

    @Test fun `the saved turn comes back the same`() {
        val turn = next(next(null))
        assertEquals(turn, PhotoTurn.decode(turn.encode()))
        assertEquals(null, PhotoTurn.decode("oops"))
        assertEquals(null, PhotoTurn.decode(null))
    }

    // ---- some of the new photos did not load (22.12): the rest comes from those on the phone, never one photo alone

    @Test fun `nothing loaded - different photos of the phone take all the places`() {
        val got = PhotoTurns.fill(emptyList(), pool, 4, evening = false, random = random)
        assertEquals(4, got.map { it.title }.toSet().size)
    }

    @Test fun `what did load stays first and does not come twice`() {
        val got = PhotoTurns.fill(listOf(pool[7]), pool, 3, evening = false, random = random)
        assertEquals(pool[7], got.first())
        assertEquals(3, got.map { it.title }.toSet().size)
    }

    @Test fun `the photos added show other places when there is a choice`() {
        val places = (0 until 30).map { photo(it, caption = "place ${it / 10}") }
        val got = PhotoTurns.fill(listOf(places[0]), places, 3, evening = false, random = random)
        assertEquals(3, got.map { it.caption }.toSet().size)
    }

    @Test fun `one photo alone only when the phone has no other`() =
        assertEquals(listOf(pool[2]), PhotoTurns.fill(emptyList(), listOf(pool[2]), 3, evening = false, random = random))
}
