package app.smradio.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteListTest {
    private fun st(id: String, region: String) = Station(id = id, name = id, region = region)
    private val all = listOf(st("k1", "kz"), st("r1", "ru"), st("e1", "es"), st("r2", "ru"), st("k2", "kz"), st("r3", "ru"))
    private fun list(hearts: Set<String>, region: String = "ru", world: Boolean = true) = FavoriteList.of(all, hearts, region, world, listOf("es", "ru", "kz"))
    private fun FavoriteList.ids() = stations.map { it.id }

    @Test fun `the country has its own hearts only`() {
        val l = list(setOf("r1", "k1"), world = false)
        assertEquals(listOf("r1"), l.ids())
        assertTrue(l.choice); assertFalse(l.world)
    }

    @Test fun `the world begins with the open country, then country by country`() =
        assertEquals(listOf("r1", "r2", "e1", "k1", "k2"), list(setOf("k2", "k1", "e1", "r2", "r1")).ids())

    @Test fun `a country nobody put in order comes last`() =
        assertEquals(listOf("e1", "k1", "r1"), FavoriteList.of(all, setOf("r1", "k1", "e1"), "es", true, listOf("kz")).ids())

    @Test fun `hearts in one country leave nothing to choose, even with the world chosen`() {
        val l = list(setOf("r1", "r3"))
        assertFalse(l.choice || l.world)
        assertEquals(listOf("r1", "r3"), l.ids())
        assertFalse("another country is open and has none", list(setOf("r1"), region = "kz").shown)
    }

    @Test fun `a country without hearts keeps the choice in sight`() {
        val l = list(setOf("k1", "e1"), world = false)
        assertTrue(l.shown && l.stations.isEmpty())
        assertEquals(listOf("e1", "k1"), list(setOf("k1", "e1")).ids())
    }
}
