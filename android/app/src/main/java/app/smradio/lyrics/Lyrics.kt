package app.smradio.lyrics

/** Lyrics of one song: synced [lines] (may be empty), the plain text, or nothing for an instrumental. */
data class Lyrics(val lines: List<LrcLine>, val plain: String?, val instrumental: Boolean)

/** Where the lyrics come from ([LrclibLyrics] in the app, a fake in tests). Blocking; null = not in the database. */
interface LyricsRepository {
    suspend fun find(song: Song): Lyrics?
}
