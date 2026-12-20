package app.smradio.lyrics

/**
 * Is it the same song? Stations write one song in several ways: "MACAN/БАСТА", "MACAN, Баста", "MACAN feat. Баста".
 * Only the first artist counts, without radio versions ([TrackName]), in any case.
 */
object SongMatch {
    /** the same song in the same version: a remix is another one */
    fun same(s: Song): String {
        val clean = TrackName.of(s.artist, s.title, null) ?: s
        return "${plain(clean.artist.split(CO_ARTISTS).firstOrNull { it.isNotBlank() }.orEmpty())}|${plain(clean.title)}"
    }

    /** the same words: a "(… Remix)" / "(… Mix)" is dropped too (D-125) */
    fun sameWords(s: Song): String = same(s.copy(title = s.title.replace(REMIX, "")))

    private fun plain(s: String) = s.lowercase().replace('ё', 'е').replace(SPACES, " ").trim()

    private val CO_ARTISTS = Regex("""\s*[/&,;]\s*""")
    private val SPACES = Regex("""\s+""")
    private val REMIX = Regex("""\s*[(\[][^)\]]*\b(re)?mix\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
}
