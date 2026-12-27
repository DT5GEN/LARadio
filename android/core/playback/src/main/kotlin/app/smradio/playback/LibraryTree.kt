package app.smradio.playback

import app.smradio.data.Genre
import app.smradio.data.Catalog
import app.smradio.data.Station

/**
 * The tree media browsers see (Android Auto, other car or watch apps): the root holds "favorites" (when there are
 * any), the genres that have playable stations in the catalog's order, then "recordings" (when there are any).
 * Plain Kotlin; the service turns [Node]s into Media3 items.
 */
object LibraryTree {
    const val ROOT = "root"
    const val FAVORITES = "favorites"
    const val RECORDINGS = "recordings"
    const val GENRE = "genre:"

    enum class Kind { FAVORITES, GENRE, RECORDINGS, STATION, RECORDING }

    /** a recording as the tree needs it (the app's Recording lives with the files) */
    class Rec(val id: String, val title: String, val subtitle: String, val timeMs: Long)

    /** [genreId] for a genre folder (its title is given by the app), [station] for a station */
    class Node(val id: String, val kind: Kind, val title: String, val subtitle: String = "", val station: Station? = null) {
        val browsable get() = kind == Kind.FAVORITES || kind == Kind.GENRE || kind == Kind.RECORDINGS
    }

    fun children(parentId: String, catalog: Catalog, favorites: Set<String>, recordings: List<Rec>, genreName: (Genre) -> String): List<Node> {
        val playable = catalog.stations.filter { it.playable }
        return when {
            parentId == ROOT -> buildList {
                if (playable.any { it.id in favorites }) add(Node(FAVORITES, Kind.FAVORITES, ""))
                catalog.genres.sortedBy { it.order }
                    .filter { g -> playable.any { g.id in it.genres } }
                    .forEach { add(Node(GENRE + it.id, Kind.GENRE, genreName(it))) }
                if (recordings.isNotEmpty()) add(Node(RECORDINGS, Kind.RECORDINGS, ""))
            }
            parentId == FAVORITES -> playable.filter { it.id in favorites }.map { it.node() }
            parentId == RECORDINGS -> recordings.sortedByDescending { it.timeMs }.map { Node(MediaIds.recording(it.id), Kind.RECORDING, it.title, it.subtitle) }
            parentId.startsWith(GENRE) -> parentId.removePrefix(GENRE).let { g -> playable.filter { g in it.genres }.map { it.node() } }
            else -> emptyList()
        }
    }

    /** Media browsers ask page by page. */
    fun <T> page(list: List<T>, page: Int, pageSize: Int): List<T> {
        if (pageSize <= 0 || page < 0) return list
        val from = page.toLong() * pageSize
        if (from >= list.size) return emptyList()
        return list.subList(from.toInt(), minOf(list.size, from.toInt() + pageSize))
    }

    private fun Station.node() = Node(id, Kind.STATION, name, listOfNotNull(frequency.takeIf { it != "WEB" }, description).joinToString(" · "), this)
}
