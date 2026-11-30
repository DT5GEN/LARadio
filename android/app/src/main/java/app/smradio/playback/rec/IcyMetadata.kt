package app.smradio.playback.rec

/** A StreamTitle as shown to the listener, and whether it announces a song. */
data class IcyTitle(val text: String, val music: Boolean)

/** Reading the ICY metadata blocks that Shoutcast/Icecast servers put between the audio bytes. */
object IcyMetadata {
    private val closed = Regex("StreamTitle='(.*?)';", RegexOption.DOT_MATCHES_ALL)
    private val open = Regex("StreamTitle='(.*)'")
    private val tritonText = Regex("text=\"(.*?)\"")
    private val tritonSpot = Regex("song_spot=\"(.*?)\"")

    /** The StreamTitle of one metadata block (UTF-8, or Latin-1 when the bytes are not valid UTF-8), null if empty. */
    fun streamTitle(raw: ByteArray): String? {
        var text = String(raw, Charsets.UTF_8)
        if (text.contains('�')) text = String(raw, Charsets.ISO_8859_1)
        text = text.trimEnd('\u0000')
        val title = (closed.find(text) ?: open.find(text))?.groupValues?.get(1)?.trim()
        return title?.takeIf { it.isNotEmpty() }
    }

    /**
     * Triton/StreamTheWorld stations send `text="Artist - Title" song_spot="M"`: "M" is music, anything else is a
     * jingle, an ad or a station id. Other stations often show their own [stationName] while no song is playing.
     */
    fun classify(title: String, stationName: String?): IcyTitle {
        if (title.contains("text=\"") || title.contains("song_spot=")) {
            val text = tritonText.find(title)?.groupValues?.get(1)?.trim() ?: ""
            val spot = tritonSpot.find(title)?.groupValues?.get(1)
            return IcyTitle(text, spot == null || spot.equals("M", ignoreCase = true))
        }
        return IcyTitle(title, !(stationName != null && title.equals(stationName, ignoreCase = true)))
    }
}
