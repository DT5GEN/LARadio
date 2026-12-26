package app.smradio.playback.rec

/** A StreamTitle as shown to the listener, and whether it announces a song. */
data class IcyTitle(val text: String, val music: Boolean)

/** Reading the ICY metadata blocks that Shoutcast/Icecast servers put between the audio bytes. */
object IcyMetadata {
    private val closed = Regex("StreamTitle='(.*?)';", RegexOption.DOT_MATCHES_ALL)
    private val open = Regex("StreamTitle='(.*)'")
    private val tritonText = Regex("text=\"(.*?)\"")
    private val tritonSpot = Regex("song_spot=\"(.*?)\"")

    /**
     * The StreamTitle of one metadata block, null if empty. UTF-8; when the bytes are not valid UTF-8, a title whose
     * letters are mostly bytes 0xC0–0xFF is Windows-1251 (Cyrillic stations, «Айсын FM» 06.12), otherwise Latin-1.
     */
    fun streamTitle(raw: ByteArray): String? {
        val utf8 = String(raw, Charsets.UTF_8)
        val validUtf8 = !utf8.contains('\ufffd')
        val text = (if (validUtf8) utf8 else String(raw, Charsets.ISO_8859_1)).trimEnd('\u0000')
        var title = (closed.find(text) ?: open.find(text))?.groupValues?.get(1)?.trim() ?: return null
        if (!validUtf8 && mostlyHigh(title)) title = String(title.toByteArray(Charsets.ISO_8859_1), WINDOWS_1251)
        return title.takeIf { it.isNotEmpty() }
    }

    /** Could [raw] be a metadata block at all: text has no control characters. Sound in its place means a lost count. */
    fun isText(raw: ByteArray): Boolean = raw.none { it in 1..8 || it in 14..31 }

    private val WINDOWS_1251 = charset("windows-1251")

    /** More than half of the letters are 0xC0–0xFF: single-byte Cyrillic, not Latin with a few accents. */
    private fun mostlyHigh(latin1: String): Boolean {
        val high = latin1.count { it.code >= 0xC0 }
        val letters = high + latin1.count { it.code < 0x80 && it.isLetter() }
        return letters > 0 && high * 2 > letters
    }

    private val iheartTitle = Regex("title=\"(.*?)\"")
    private val iheartArtist = Regex("artist=\"(.*?)\"")
    private val adMarker = Regex("spot block", RegexOption.IGNORE_CASE)

    /**
     * Triton/StreamTheWorld and iHeart send structured titles:
     *  - `Artist - text="Title" song_spot="M" …`
     *  - `title="Title",artist="Artist",url="song_spot="F" …"`
     *  - `- text="Spot Block End" …` around ad breaks.
     * song_spot "T" is a station id / sweeper; "M" and "F" are songs (seen on REAL 92.3). Unknown values count as songs:
     * refusing to record a real song is worse than recording a jingle. Other stations often show their own
     * [stationName] while no song is playing.
     */
    fun classify(title: String, stationName: String?): IcyTitle {
        if (isJunk(title)) return IcyTitle("", false)
        val structured = title.contains("text=\"") || title.contains("song_spot=") || title.startsWith("title=\"")
        if (!structured) return IcyTitle(TakeTitle.once(title), !(stationName != null && title.equals(stationName, ignoreCase = true)))
        val spot = tritonSpot.find(title)?.groupValues?.get(1)
        val text = if (title.startsWith("title=\"")) {
            val song = iheartTitle.find(title)?.groupValues?.get(1)?.trim().orEmpty()
            val artist = iheartArtist.find(title)?.groupValues?.get(1)?.trim().orEmpty()
            listOf(artist, song).filter { it.isNotEmpty() }.joinToString(" - ")
        } else {
            val song = tritonText.find(title)?.groupValues?.get(1)?.trim().orEmpty()
            val artist = if (title.contains(" - text=\"")) title.substringBefore(" - text=\"").trim() else ""
            listOf(artist, song).filter { it.isNotEmpty() }.joinToString(" - ")
        }
        val notMusic = text.isEmpty() || spot.equals("T", ignoreCase = true) || adMarker.containsMatchIn(text)
        return IcyTitle(TakeTitle.once(text), !notMusic)
    }

    /** The track line under the station name: the song, or null for jingles, ads, the station's own name and junk. */
    fun liveTrack(title: String, stationName: String?): String? =
        classify(title, stationName).takeIf { it.music && it.text.isNotBlank() }?.text

    /** HLS streams carry ID3 frames instead of ICY: TIT2 (title) and TPE1 (artist). */
    fun id3Track(title: String?, artist: String?): String? {
        val t = title?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val a = artist?.trim()?.takeIf { it.isNotEmpty() }
        return TakeTitle.once(if (a != null) "$a - $t" else t)
    }

    private val webAddress = Regex("""^(https?://|www\.)\S+$""", RegexOption.IGNORE_CASE)

    /** Not a title at all: a JSON blob some stations send, a web address, a lone dash. */
    fun isJunk(title: String): Boolean {
        val t = title.trim()
        return t.startsWith("{") || t.startsWith("[") || webAddress.matches(t) || t.all { it == '-' || it.isWhitespace() }
    }
}
