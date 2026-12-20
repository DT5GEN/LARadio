package app.smradio.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Stations of the user's countries as the "Countries" screen sees them (a fake in tests). */
interface CountryStations {
    /** country code -> (last sync time, number of stations) */
    val syncInfo: StateFlow<Map<String, Pair<Long, Int>>>
    /** Downloads the stations of a country; returns how many there are. */
    suspend fun syncCountry(code: String): Int
    /** Checks that the stream plays, then saves the station; returns 0 if it was already there. */
    suspend fun addManual(code: String, name: String, address: String, genre: String, freq: String): Int
    /** Radio Browser json / m3u / pls / xspf; returns how many stations were new. */
    suspend fun importText(code: String, text: String): Int
}

/** The country tabs of a new installation, the first one open ("la" = the curated Los Angeles list). */
val DEFAULT_REGIONS = listOf("ru", "es", "la")

/** The country tabs (at most three) and the open one ([Prefs] in the app). */
interface CountrySelection {
    val selectedRegions: Flow<List<String>>
    suspend fun saveSelectedRegions(ids: List<String>)
    suspend fun saveRegion(id: String)
}

class CatalogCountryStations(private val repo: CatalogRepository) : CountryStations {
    override val syncInfo: StateFlow<Map<String, Pair<Long, Int>>> get() = repo.syncInfo

    override suspend fun syncCountry(code: String): Int = repo.syncCountry(code).stations.size

    override suspend fun addManual(code: String, name: String, address: String, genre: String, freq: String): Int {
        val ok = repo.checker.check(address)
        return repo.addUserStations(listOf(userStation(code, name, ok.url, genre, ok.format, freq, ok.bitrate)))
    }

    override suspend fun importText(code: String, text: String): Int = repo.importText(code, text)
}
