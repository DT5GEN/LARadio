package app.smradio.lyrics

/** A song to look up: artist and title cleaned for the search, length when known (saved recordings). */
data class Song(val artist: String, val title: String, val durationSec: Int? = null)

/**
 * Artist and title from what a station sends ("Artist - Title") or from a saved recording. Radio versions
 * ("(Clean)", "[Radio Edit]", "(Remastered 2011)") and featured artists are left out: the lyrics database knows
 * the song under its plain name.
 */
object TrackName {
    private val FEAT_IN_BRACKETS = Regex("""\s*[(\[]\s*(feat\.?|ft\.?|featuring)\s[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val VERSION = Regex("""\s*[(\[][^)\]]*(clean|explicit|radio|edit|remaster|version|mono|stereo)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val FEAT = Regex("""\s+(feat\.?|ft\.?|featuring)\s.*$""", RegexOption.IGNORE_CASE)

    fun parse(text: String?): Song? {
        if (text == null) return null
        val i = text.indexOf(" - ")
        if (i <= 0) return null
        val artist = clean(text.substring(0, i))
        val title = clean(text.substring(i + 3))
        return if (artist.isEmpty() || title.isEmpty()) null else Song(artist, title)
    }

    fun of(artist: String?, title: String, durationSec: Int?): Song? {
        if (artist.isNullOrBlank()) return parse(title)?.copy(durationSec = durationSec)
        val t = clean(title)
        return if (t.isEmpty()) null else Song(clean(artist), t, durationSec)
    }

    private fun clean(s: String): String = s.replace(FEAT_IN_BRACKETS, "").replace(VERSION, "").replace(FEAT, "").trim()
}
