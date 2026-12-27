package app.smradio.playback

/** Media ids of the session: a station id, or "rec:<recording id>" for a saved recording. */
object MediaIds {
    private const val REC = "rec:"
    /** begins the id of a file another app has asked to play: it cannot be put back later */
    const val OPENED = "open-"
    fun recording(id: String): String = REC + id
    fun isRecording(mediaId: String?): Boolean = mediaId?.startsWith(REC) == true
    fun recordingId(mediaId: String?): String? = mediaId?.takeIf { isRecording(it) }?.removePrefix(REC)
    fun isOpened(mediaId: String?): Boolean = mediaId?.startsWith(REC + OPENED) == true
}

/**
 * The station (or recording) that played last and the list it was chosen from (so ⏮ ⏭ keep working), remembered across process
 * death. Plain Kotlin; stored by [app.smradio.data.Prefs] as text.
 */
data class LastStation(val stationId: String, val playlist: List<String>, val positionMs: Long = 0) {

    data class Restore(val ids: List<String>, val index: Int)

    /** The list to put back into the player, without stations that left the catalog; null if the station itself left. */
    fun restore(catalogIds: Set<String>): Restore? {
        if (stationId !in catalogIds) return null
        val ids = playlist.filter { it in catalogIds }.distinct()
        val list = if (stationId in ids) ids else listOf(stationId) + ids
        return Restore(list, list.indexOf(stationId))
    }

    /** At most [MAX_LIST] entries, keeping a window around the station. */
    fun trimmed(): LastStation {
        if (playlist.size <= MAX_LIST) return this
        val at = playlist.indexOf(stationId).coerceAtLeast(0)
        val from = (at - MAX_LIST / 2).coerceIn(0, playlist.size - MAX_LIST)
        return copy(playlist = playlist.subList(from, from + MAX_LIST))
    }

    fun encode(): String = (listOfNotNull(positionMs.takeIf { it > 0 }?.let { POS + it }, stationId) + playlist).joinToString("\n")

    companion object {
        const val MAX_LIST = 500
        private const val POS = "pos:"

        fun decode(text: String?): LastStation? {
            var lines = text?.lines()?.filter { it.isNotEmpty() }.orEmpty()
            val pos = lines.firstOrNull()?.takeIf { it.startsWith(POS) }?.removePrefix(POS)?.toLongOrNull()
            if (pos != null) lines = lines.drop(1)
            if (lines.isEmpty()) return null
            return LastStation(lines.first(), lines.drop(1), pos ?: 0)
        }
    }
}
