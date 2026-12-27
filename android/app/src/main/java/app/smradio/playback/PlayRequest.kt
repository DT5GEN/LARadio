package app.smradio.playback

import app.smradio.data.Station
import app.smradio.playback.rec.Recording

/**
 * What a play request turns into (D-130, moved out of PlaybackService): controllers — the app's screens, Android
 * Auto, a voice assistant — send items with only an id (or, for a voice request, only words); the service picks the
 * real source: a saved song's file or a station's best stream for the quality. Plain Kotlin, unit-tested.
 */
object PlayRequest {
    /** [query]: the words of a voice request ("play Power 106"), whose [id] is empty */
    data class Ask(val id: String, val query: String? = null)

    sealed interface Entry {
        data class Saved(val recording: Recording) : Entry
        data class Radio(val station: Station, val url: String) : Entry
    }

    /** [voice]: each voice request and the station id it found (null: nothing) — for the log */
    data class Result(val entries: List<Entry>, val dropped: Int, val voice: List<Pair<String, String?>>)

    fun resolve(asks: List<Ask>, stations: List<Station>, recordings: List<Recording>, quality: QualityPref, words: StationSearch.Words = StationSearch.Words()): Result {
        val byId = stations.associateBy { it.id }
        val saved = recordings.associateBy { MediaIds.recording(it.id) }
        val playable = stations.filter { it.playable }
        val voice = mutableListOf<Pair<String, String?>>()
        var dropped = 0
        val entries = asks.mapNotNull { ask ->
            saved[ask.id]?.let { return@mapNotNull Entry.Saved(it) }
            val station = if (ask.id.isEmpty() && ask.query != null) {
                StationSearch.best(ask.query, playable, words).also { voice += ask.query to it?.id }
            } else byId[ask.id]
            val url = station?.let { StreamSelector.order(it, quality).firstOrNull()?.url }
            if (station == null || url == null) { dropped++; null } else Entry.Radio(station, url)
        }
        return Result(entries, dropped, voice)
    }

    enum class Fix { NONE, SHIFTED, MISSING }
    data class Pick(val index: Int, val fix: Fix)

    /**
     * The chosen item is found again by its id after the list was resolved: when some entries were dropped, the
     * plain start index would point at a different station (the old "previous station plays" symptom).
     */
    fun pick(wanted: String?, ids: List<String>, startIndex: Int): Pick {
        if (wanted == null) return Pick(0, Fix.NONE)
        val i = ids.indexOf(wanted)
        return when {
            i < 0 -> Pick(0, Fix.MISSING)
            i != startIndex -> Pick(i, Fix.SHIFTED)
            else -> Pick(i, Fix.NONE)
        }
    }
}
