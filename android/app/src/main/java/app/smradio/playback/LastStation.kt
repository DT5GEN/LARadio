package app.smradio.playback

/**
 * The station that played last and the list it was chosen from (so ⏮ ⏭ keep working), remembered across process
 * death. Plain Kotlin; stored by [app.smradio.data.Prefs] as text.
 */
data class LastStation(val stationId: String, val playlist: List<String>) {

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

    fun encode(): String = (listOf(stationId) + playlist).joinToString("\n")

    companion object {
        const val MAX_LIST = 500

        fun decode(text: String?): LastStation? {
            val lines = text?.lines()?.filter { it.isNotEmpty() }.orEmpty()
            if (lines.isEmpty()) return null
            return LastStation(lines.first(), lines.drop(1))
        }
    }
}
