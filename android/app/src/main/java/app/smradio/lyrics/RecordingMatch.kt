package app.smradio.lyrics

import app.smradio.playback.rec.Recording

/**
 * The saved recording of a song, to play paragraphs of its lyrics from. Names are compared the way the lyrics are
 * looked up ([TrackName]: no radio versions, no featured artists, any case). A whole recording is better than a newer
 * one saved from the middle; among equals the newest. Unreadable files and whole broadcasts are left out.
 */
object RecordingMatch {
    fun find(song: Song, recordings: List<Recording>): Recording? {
        val want = key(song)
        return recordings
            .filter { !it.broken && it.kind == "song" }
            .filter { r -> TrackName.of(r.artist, r.title, r.durationSec)?.let(::key) == want }
            .sortedWith(compareBy<Recording> { it.partial }.thenByDescending { it.timeMs })
            .firstOrNull()
    }

    /**
     * Looser than the lookup: stations write co-artists as "Ice Cube / Das Efx" and a text may be saved for the
     * remix, while the words (and the paragraphs to play) are the same song (D-125). So only the first artist counts
     * and a "(… Remix)" / "(… Mix)" is dropped from the title.
     */
    private fun key(s: Song): String {
        val clean = TrackName.of(s.artist, s.title, null) ?: s
        val artist = clean.artist.split(CO_ARTISTS).first().trim()
        val title = clean.title.replace(REMIX, "").trim()
        return "${artist.lowercase()}|${title.lowercase()}"
    }

    private val CO_ARTISTS = Regex("""\s*[/&,]\s*""")
    private val REMIX = Regex("""\s*[(\[][^)\]]*\b(re)?mix\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
}
