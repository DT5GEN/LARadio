package app.smradio.playback

import app.smradio.data.Station
import app.smradio.playback.rec.Recording

/** The listener's recordings instead of a radio that has no network (D-229). */
object OwnRecordings {
    /** those that can be read; whole broadcasts only when there are no songs */
    fun good(all: List<Recording>): List<Recording> = all.filter { !it.broken }.let { good -> good.filter { it.kind == "song" }.ifEmpty { good } }

    /** The ids in a random order that begins with [station] and its genres. */
    fun order(list: Collection<Recording>, station: Station?): List<String> =
        OfflineOffer.order(list.map { OfflineOffer.Own(it.id, it.stationId, it.genres) }, station?.id, station?.genres.orEmpty())
}
