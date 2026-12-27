package app.smradio.data

import app.smradio.debug.DebugLog
import app.smradio.playback.StationLink
import kotlinx.coroutines.CancellationException

/** Finds the station of a link ([SharedStations]); a fake in the tests. */
interface StationFinder {
    /** in the lists of the app, at once */
    fun known(link: StationLink): Station?
    /** Asks for it on the net; null: there is no such station. Throws when nobody could be asked. */
    suspend fun find(link: StationLink): Station?
    /** the listener wants it: it stays in the app */
    suspend fun keep(station: Station)
}

/**
 * The station of a link by its id (D-228): in the catalog, else in Radio Browser by the name, else in the list of its
 * country (it may have another name by now). The address of the stream comes from there, never from the link; the three countries of the listener stay.
 */
class SharedStations(private val catalog: CatalogRepository) : StationFinder {
    override fun known(link: StationLink): Station? = catalog.full.stations.find { it.id == link.id }

    override suspend fun find(link: StationLink): Station? {
        val start = link.uuidStart
        if (start == null) {
            // chosen by hand or of Los Angeles: only the catalog of the app has it
            if (!catalog.update()) throw UserError(app.smradio.text.UiText.res(app.smradio.R.string.shared_no_network), "каталог не загрузился")
            return known(link)
        }
        // one station is asked for in a second, the whole list of a country may take a minute
        var trouble: Exception? = null
        if (link.name.isNotBlank()) try {
            catalog.search(link.country, link.name, start)?.let { return it }
            DebugLog.i("Share", "по названию нет ${link.id} — загружаю список страны ${link.country}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            trouble = e
        }
        try {
            catalog.syncCountry(link.country)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DebugLog.w("Share", "список страны ${link.country} не загрузился: ${e.message}")
            // the search did answer: what it said stands
            if (trouble != null || link.name.isBlank()) throw e
        }
        return known(link)
    }

    override suspend fun keep(station: Station) = catalog.keepShared(station)
}
