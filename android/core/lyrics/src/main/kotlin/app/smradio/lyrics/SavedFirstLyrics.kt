package app.smradio.lyrics

import java.io.IOException

/**
 * Lyrics for the song that plays: the text the listener has saved, then the database ([online], which keeps a cache).
 * A saved text needs no network (D-174). A text kept for a recording ([SavedLyrics.auto]) opens at once for that
 * recording only: on the radio and for another length the database answers, as before. When the database has nothing or
 * does not answer, a saved text of another version of the song (a remix) is better than none.
 */
class SavedFirstLyrics(private val saved: SavedLyricsLibrary, private val online: LyricsRepository) : LyricsRepository {
    override suspend fun find(song: Song): Lyrics? {
        first(song)?.let { return it }
        val found = try {
            online.find(song)
        } catch (e: IOException) {
            return sameWords(song) ?: throw e
        }
        return found ?: sameWords(song)
    }

    override suspend fun known(song: Song): Lyrics? = first(song) ?: online.known(song) ?: sameWords(song)

    private fun first(song: Song): Lyrics? = SavedLyrics.find(saved.items.value, song)?.takeIf { !it.auto || it.fits(song) }?.lyrics

    private fun sameWords(song: Song): Lyrics? {
        SavedLyrics.find(saved.items.value, song)?.let { return it.lyrics }
        val want = SongMatch.sameWords(song)
        return saved.items.value.filter { SongMatch.sameWords(it.song) == want }
            .maxWithOrNull(compareBy<SavedLyrics> { !it.auto }.thenBy { it.savedAt })?.lyrics
    }
}
