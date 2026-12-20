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
) {
    companion object {
        fun of(catalog: Catalog, selectedIds: List<String>, savedRegion: String): RegionView {
            val tabs = selectedIds.mapNotNull { id -> catalog.regions.find { it.id == id } ?: regionOf(id) }
                .ifEmpty { catalog.regions.take(1) }
            val regionId = tabs.find { it.id == savedRegion }?.id ?: tabs.firstOrNull()?.id ?: "la"
            val stations = catalog.stations.filter { it.region == regionId }
            val genres = catalog.genres.filter { g -> stations.any { g.id in it.genres } }
            return RegionView(tabs, regionId, stations, catalog.copy(stations = stations, genres = genres))
        }
    }
}
