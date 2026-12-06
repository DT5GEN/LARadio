package app.smradio.playback

/**
 * The two lines of the notification and lock-screen player (D-144): "Artist — Title" and the station when the stream
 * names the song, otherwise the station and its frequency and genre — never the station name twice.
 */
data class NowPlayingText(val title: String, val subtitle: String) {
    /** A status that matters more than the second line, e.g. a scheduled recording running now (D-153). */
    fun withStatus(status: String?): NowPlayingText = if (status.isNullOrBlank()) this else copy(subtitle = status)

    companion object {
        fun of(track: String?, station: String, about: String?): NowPlayingText {
            val song = track?.trim()?.takeIf { it.isNotEmpty() }
            if (song != null) {
                val dash = song.indexOf(" - ")
                val shown = if (dash > 0) song.substring(0, dash).trim() + " — " + song.substring(dash + 3).trim() else song
                return NowPlayingText(shown, station)
            }
            return NowPlayingText(station, about?.trim()?.takeIf { it.isNotEmpty() } ?: "ON AIR")
        }
    }
}
