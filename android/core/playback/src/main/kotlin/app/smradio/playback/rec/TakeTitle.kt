package app.smradio.playback.rec

/** "Artist - Song" as stations send it, split for the file's tags and the recordings list. */
object TakeTitle {
    data class Parts(val artist: String?, val song: String?)

    fun split(title: String?): Parts {
        if (title == null || " - " !in title) return Parts(null, title)
        return Parts(title.substringBefore(" - ").takeIf { it.isNotEmpty() }, title.substringAfter(" - "))
    }

    private val dash = Regex("""\s+[-–—]\s+""")
    private val spaces = Regex("""\s+""")

    /** Some stations send the artist once more inside the title: "KAZKA - KAZKA - Plakala" is "KAZKA - Plakala". */
    fun once(text: String): String {
        val first = dash.find(text) ?: return text
        val song = text.substring(first.range.last + 1)
        return text.substring(0, first.range.last + 1) + songOnce(text.substring(0, first.range.first), song)
    }

    /** [song] without the whole name of the [artist] and a dash before it; a name that only begins alike stays, and so does a song called as its artist. */
    fun songOnce(artist: String?, song: String): String {
        val name = artist?.let(::plain)?.takeIf { it.isNotEmpty() } ?: return song
        var left = song
        while (true) {
            val at = dash.find(left) ?: return left
            val rest = left.substring(at.range.last + 1)
            if (rest.isBlank() || !plain(left.substring(0, at.range.first)).equals(name, ignoreCase = true)) return left
            left = rest
        }
    }

    private fun plain(s: String) = s.trim().replace(spaces, " ")
}
