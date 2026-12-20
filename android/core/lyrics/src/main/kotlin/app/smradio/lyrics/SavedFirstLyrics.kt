package app.smradio.lyrics

import java.io.IOException

/**
 * Lyrics for the song that plays: the text the listener has saved, then the database ([online], which keeps a cache).
 * A saved text needs no network (D-174). When the database has nothing or does not answer, a saved text of another
 * version of the song (a remix) is better than none.
 */
class SavedFirstLyrics(private val saved: SavedLyricsLibrary, private val online: LyricsRepository) : LyricsRepository {
    override suspend fun find(song: Song): Lyrics? {
        SavedLyrics.find(saved.items.value, song)?.let { return it.lyrics }
        val found = try {
            online.find(song)
        } catch (e: IOException) {
            return sameWords(song) ?: throw e
        }
        return found ?: sameWords(song)
    }

    private fun sameWords(song: Song): Lyrics? {
        val want = SongMatch.sameWords(song)
        return saved.items.value.filter { SongMatch.sameWords(it.song) == want }.maxByOrNull { it.savedAt }?.lyrics
    }
}
