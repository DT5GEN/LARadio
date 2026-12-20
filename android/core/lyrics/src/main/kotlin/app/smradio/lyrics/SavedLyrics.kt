package app.smradio.lyrics

import app.smradio.io.writeTextAtomically
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

@Serializable
data class SavedLine(val t: Long, val text: String)

/** A song's lyrics the user starred. Kept only on this phone, for personal reading and learning. */
@Serializable
data class SavedLyrics(
    val key: String,
    val artist: String,
    val title: String,
    val durationSec: Int? = null,
    val lines: List<SavedLine> = emptyList(),
    val plain: String? = null,
    val savedAt: Long = 0,
) {
    val song: Song get() = Song(artist, title, durationSec)
    val lyrics: Lyrics get() = Lyrics(lines.map { LrcLine(it.t, it.text) }, plain, instrumental = false)

    companion object {
        fun keyOf(artist: String, title: String): String = "${artist.trim().lowercase()}|${title.trim().lowercase()}"

        /** The saved text of [song]: under exactly this name, otherwise under another spelling of it ([SongMatch]). */
        fun find(items: List<SavedLyrics>, song: Song): SavedLyrics? {
            val key = keyOf(song.artist, song.title)
            items.firstOrNull { it.key == key }?.let { return it }
            val want = SongMatch.same(song)
            return items.filter { SongMatch.same(it.song) == want }.maxByOrNull { it.savedAt }
        }

        fun of(song: Song, lyrics: Lyrics, now: Long) = SavedLyrics(
            keyOf(song.artist, song.title), song.artist, song.title, song.durationSec,
            lyrics.lines.map { SavedLine(it.timeMs, it.text) }, lyrics.plain, now,
        )

        /** Newest first; every word of [query] must appear in the artist, the title or the text. */
        fun filter(items: List<SavedLyrics>, query: String): List<SavedLyrics> {
            val words = query.lowercase().split(' ').filter { it.isNotBlank() }
            return items.sortedByDescending { it.savedAt }.filter { s ->
                if (words.isEmpty()) return@filter true
                val hay = buildString {
                    append(s.artist).append(' ').append(s.title).append(' ')
                    s.lines.forEach { append(it.text).append(' ') }
                    append(s.plain.orEmpty())
                }.lowercase()
                words.all { it in hay }
            }
        }
    }
}

/** Where saved lyrics live ([FileSavedLyricsLibrary] in the app, a fake in tests). */
interface SavedLyricsLibrary {
    val items: StateFlow<List<SavedLyrics>>
    fun save(item: SavedLyrics)
    fun remove(key: String)
}

/** One JSON file in the app's private storage; small (text only), read once at start. */
class FileSavedLyricsLibrary(private val file: File) : SavedLyricsLibrary {
    private val json = Json { ignoreUnknownKeys = true }
    private val _items = MutableStateFlow(load())
    override val items: StateFlow<List<SavedLyrics>> = _items.asStateFlow()

    @Synchronized override fun save(item: SavedLyrics) = write(_items.value.filter { it.key != item.key } + item)

    @Synchronized override fun remove(key: String) = write(_items.value.filter { it.key != key })

    private fun write(list: List<SavedLyrics>) {
        _items.value = list
        try {
            file.writeTextAtomically(json.encodeToString(ListSerializer(SavedLyrics.serializer()), list))
        } catch (_: java.io.IOException) {
            // the list on screen stays; the next save writes it again
        }
    }

    private fun load(): List<SavedLyrics> = try {
        if (file.isFile) json.decodeFromString(ListSerializer(SavedLyrics.serializer()), file.readText()) else emptyList()
    } catch (_: Throwable) {
        emptyList()
    }
}
