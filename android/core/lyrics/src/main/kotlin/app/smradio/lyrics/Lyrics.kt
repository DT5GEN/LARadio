package app.smradio.lyrics

/** Lyrics of one song: synced [lines] (may be empty), the plain text, or nothing for an instrumental. */
data class Lyrics(
    val lines: List<LrcLine>,
    val plain: String?,
    val instrumental: Boolean,
    /** the song's length from the database, when it says (D-136) */
    val durationSec: Int? = null,
)

/**
 * How long the song is (D-136): the database length, otherwise the last sung line plus a short outro; null when
 * only plain text is known. A song recording uses it to stop when the station sends no next title.
 */
fun Lyrics.songLengthMs(): Long? =
    durationSec?.let { it * 1000L } ?: lines.lastOrNull()?.let { it.timeMs + OUTRO_MS }

private const val OUTRO_MS = 30_000L

/** The lines are at the same times, so a shift found for one text is right for the other. */
fun Lyrics.sameTimes(other: Lyrics): Boolean = lines.map { it.timeMs } == other.lines.map { it.timeMs }

/** Where the lyrics come from ([LrclibLyrics] in the app, a fake in tests). Blocking; null = not in the database. */
interface LyricsRepository {
    suspend fun find(song: Song): Lyrics?
    /** What [find] would answer without the network; null: it would have to ask. */
    suspend fun known(song: Song): Lyrics? = null
}

/** One result of a search in the lyrics database: the song, its album and its text (the answer carries it). */
data class LyricsHit(val song: Song, val album: String?, val lyrics: Lyrics)

/** Search in the whole lyrics database by artist, title or words. */
interface LyricsSearch {
    suspend fun search(query: String): List<LyricsHit>
}

/** Translates a piece of lyrics into the language [to] (BCP-47 code), detecting the source language itself. */
interface Translator {
    suspend fun translate(text: String, to: String): String
    /** Several paragraphs at once (an AI service does them in one request); by default one by one. */
    suspend fun translateMany(texts: List<String>, to: String): List<String> = texts.map { translate(it, to) }
}
