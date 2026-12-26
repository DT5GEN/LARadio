package app.smradio.playback

import app.smradio.data.Catalog
import app.smradio.data.Genre
import app.smradio.data.Station
import app.smradio.data.Stream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Android Auto (and other media browsers) see: favorites, genres with stations, recordings. */
class LibraryTreeTest {
    private fun st(id: String, vararg genres: String, playable: Boolean = true) =
        Station(id, id.uppercase(), genres = genres.toList(), streams = if (playable) listOf(Stream("https://x/$id")) else emptyList())

    private val catalog = Catalog(
        genres = listOf(Genre("rock", "Rock", "Рок", order = 2), Genre("hiphop", "Hip-Hop", "Хип-хоп", order = 1), Genre("jazz", "Jazz", "Джаз", order = 3)),
        stations = listOf(st("kpwr", "hiphop"), st("krrl", "hiphop"), st("kroq", "rock"), st("dead", "jazz", playable = false)),
    )
    private val recs = listOf(LibraryTree.Rec("r1", "Song A", "REAL 92.3", 100), LibraryTree.Rec("r2", "Song B", "POWER 106", 200))

    @Test fun `the root has favorites, the genres in their order, then recordings`() {
        val root = LibraryTree.children(LibraryTree.ROOT, catalog, setOf("kroq"), recs) { it.nameRu }
        assertEquals(listOf(LibraryTree.FAVORITES, "genre:hiphop", "genre:rock", LibraryTree.RECORDINGS), root.map { it.id })
        assertTrue(root.all { it.browsable })
    }

    @Test fun `no favorites and no recordings — just the genres, a genre without playable stations is hidden`() {
        val root = LibraryTree.children(LibraryTree.ROOT, catalog, emptySet(), emptyList()) { it.nameRu }
        assertEquals(listOf("genre:hiphop", "genre:rock"), root.map { it.id })
    }

    @Test fun `a genre lists its playable stations`() {
        val list = LibraryTree.children("genre:hiphop", catalog, emptySet(), recs) { it.nameRu }
        assertEquals(listOf("kpwr", "krrl"), list.map { it.id })
        assertTrue(list.none { it.browsable })
    }

    @Test fun `favorites list playable favorite stations`() =
        assertEquals(listOf("kroq"), LibraryTree.children(LibraryTree.FAVORITES, catalog, setOf("kroq", "dead", "gone"), recs) { it.nameRu }.map { it.id })

    @Test fun `recordings, newest first, as session ids`() =
        assertEquals(listOf("rec:r2", "rec:r1"), LibraryTree.children(LibraryTree.RECORDINGS, catalog, emptySet(), recs) { it.nameRu }.map { it.id })

    @Test fun `a page of a long list`() {
        val many = Catalog(genres = catalog.genres, stations = (1..25).map { st("s$it", "rock") })
        val page = LibraryTree.page(LibraryTree.children("genre:rock", many, emptySet(), emptyList()) { it.nameRu }, page = 1, pageSize = 10)
        assertEquals((11..20).map { "s$it" }, page.map { it.id })
        assertTrue(LibraryTree.page(page, page = 5, pageSize = 10).isEmpty())
    }

    @Test fun `an unknown folder is empty`() = assertTrue(LibraryTree.children("nope", catalog, emptySet(), recs) { it.nameRu }.isEmpty())
}
