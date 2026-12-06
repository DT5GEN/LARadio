package app.smradio.playback.rec

/** "Artist - Song" as stations send it, split for the file's tags and the recordings list. */
object TakeTitle {
    data class Parts(val artist: String?, val song: String?)

    fun split(title: String?): Parts {
        if (title == null || " - " !in title) return Parts(null, title)
        return Parts(title.substringBefore(" - ").takeIf { it.isNotEmpty() }, title.substringAfter(" - "))
    }
}
