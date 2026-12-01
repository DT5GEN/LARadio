package app.smradio.ui

import app.smradio.data.Genre
import app.smradio.data.Station

/**
 * Station choice for a scheduled recording: one country at a time (or all), favourites first, then genres in
 * catalogue order; a search query switches to one flat list. Each station is listed under its first known genre
 * only, so it appears once (plus once among favourites).
 */
object StationPicker {
    /** Region value for "all countries". */
    const val ALL = "*"

    enum class Kind { FAVORITES, GENRE, OTHER, RESULTS }

    data class Section(val kind: Kind, val genreId: String?, val stations: List<Station>)

    fun sections(stations: List<Station>, genres: List<Genre>, region: String, query: String, favorites: Set<String>): List<Section> {
        val pool = stations.filter { it.playable && (region == ALL || it.region == region) }
        val q = query.trim().lowercase()
        if (q.isNotEmpty()) {
            val found = pool.filter { st -> listOfNotNull(st.name, st.callsign, st.frequency, st.city).any { q in it.lowercase() } }
            return if (found.isEmpty()) emptyList() else listOf(Section(Kind.RESULTS, null, found))
        }
        val ordered = genres.sortedBy { it.order }
        val known = ordered.map { it.id }.toSet()
        val byGenre = pool.groupBy { st -> st.genres.firstOrNull { it in known } }
        val out = mutableListOf<Section>()
        pool.filter { it.id in favorites }.takeIf { it.isNotEmpty() }?.let { out += Section(Kind.FAVORITES, null, it) }
        for (g in ordered) byGenre[g.id]?.let { out += Section(Kind.GENRE, g.id, it) }
        byGenre[null]?.let { out += Section(Kind.OTHER, null, it) }
        return out
    }

    /** The country of the station that is playing, if it is one of the tabs; otherwise the first tab. */
    fun startRegion(tabs: List<String>, playingRegion: String?): String =
        playingRegion?.takeIf { it in tabs } ?: tabs.firstOrNull() ?: ALL
}
