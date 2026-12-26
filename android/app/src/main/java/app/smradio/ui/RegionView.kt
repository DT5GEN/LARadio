package app.smradio.ui

import app.smradio.data.Catalog
import app.smradio.data.Region
import app.smradio.data.Station
import app.smradio.data.regionOf

/**
 * The country tabs and the chosen country: one tab per country the listener ticked (up to three, in the order
 * they were picked); everything below the tabs works on the chosen country only.
 */
internal data class RegionView(
    val tabs: List<Region>,
    val regionId: String,
    /** the stations of the chosen country */
    val stations: List<Station>,
    /** the catalog with only those stations and the genres they have */
    val catalog: Catalog,
    /** the chosen country when it is not one of the [tabs]: looked into from the address line, saved nowhere */
    val guest: Region? = null,
) {
    /** the chosen country */
    val current: Region? get() = guest ?: tabs.find { it.id == regionId }

    companion object {
        /** [guest] is shown instead of the saved country; the tabs know nothing of it. */
        fun of(catalog: Catalog, selectedIds: List<String>, savedRegion: String, guest: String? = null): RegionView {
            fun region(id: String) = catalog.regions.find { it.id == id } ?: regionOf(id)
            val tabs = selectedIds.mapNotNull { region(it) }
                .ifEmpty { catalog.regions.take(1) }
            val visited = guest?.takeIf { id -> tabs.none { it.id == id } }?.let { region(it) }
            val regionId = visited?.id ?: tabs.find { it.id == (guest ?: savedRegion) }?.id ?: tabs.find { it.id == savedRegion }?.id ?: tabs.firstOrNull()?.id ?: "la"
            val stations = catalog.stations.filter { it.region == regionId }
            val genres = catalog.genres.filter { g -> stations.any { g.id in it.genres } }
            return RegionView(tabs, regionId, stations, catalog.copy(stations = stations, genres = genres), visited)
        }
    }
}

/** Are there stations of the [genre] in the country [region]. */
internal fun Catalog.hasGenre(region: String, genre: String): Boolean = stations.any { it.region == region && genre in it.genres }
