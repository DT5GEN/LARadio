package app.smradio.data

import app.smradio.playback.LastStation
import app.smradio.playback.dsp.EqState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** What the screens need of the station catalog ([CatalogRepository]); a fake in the ViewModel tests. */
interface StationCatalog {
    /** the stations shown: without the unavailable ones while [hideDead] */
    val catalog: StateFlow<Catalog>
    /** every station, the unavailable ones included */
    val full: Catalog
    var hideDead: Boolean
    /** the catalog from the network; keeps the cached one when that fails */
    suspend fun refresh()
}

/** The listener's choices kept between launches ([Prefs]). */
interface ListenerPrefs {
    val favorites: Flow<Set<String>>
    val region: Flow<String>
    val selectedRegions: Flow<List<String>>
    /** the last radio station (for "✕ РАДИО" after the recordings) */
    val lastStation: Flow<LastStation?>
    /** the last thing played, a recording included (restored after process death) */
    val lastPlayed: Flow<LastStation?>
    suspend fun saveRegion(id: String)
    suspend fun toggleFavorite(stationId: String)
    suspend fun saveEq(state: EqState)
}

/** The background check of station availability ([HealthScanner]). */
interface StationScan {
    val state: StateFlow<ScanState>
    val running: Boolean
    fun start(regions: Set<String>, force: Boolean)
    fun stop()
}
