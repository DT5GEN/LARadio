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

/** A song's lyrics the user starred, or the text of a recorded song ([auto]). Kept only on this phone, for personal reading and learning. */
@Serializable
data class SavedLyrics(
    val key: String,
    val artist: String,
    val title: String,
    val durationSec: Int? = null,
    val lines: List<SavedLine> = emptyList(),
    val plain: String? = null,
    val savedAt: Long = 0,
    /** kept by itself for a recording ([RecordedTexts]); goes when the recording does. False: the listener's own */
    val auto: Boolean = false,
) {
    enum class Whose { OWN, RECORDED, ALL }

    val song: Song get() = Song(artist, title, durationSec)
    val lyrics: Lyrics get() = Lyrics(lines.map { LrcLine(it.t, it.text) }, plain, instrumental = false)

    companion object {
        fun keyOf(artist: String, title: String): String = "${artist.trim().lowercase()}|${title.trim().lowercase()}"

        /** The saved text of [song], the listener's own before the one of a recording. */
        fun find(items: List<SavedLyrics>, song: Song): SavedLyrics? = own(items, song) ?: pick(items.filter { it.auto }, song)

        /** The text the listener has starred. */
        fun own(items: List<SavedLyrics>, song: Song): SavedLyrics? = pick(items.filter { !it.auto }, song)

        /** [items] with the texts of recordings [texts]: they replace each other, never an own text. */
        fun withRecorded(items: List<SavedLyrics>, texts: List<SavedLyrics>): List<SavedLyrics> {
            val own = items.filter { !it.auto }.map { SongMatch.same(it.song) }.toSet()
            val add = texts.associateBy { SongMatch.same(it.song) } - own
            return items.filter { !it.auto || SongMatch.same(it.song) !in add } + add.values
        }

        /** Under exactly this name, otherwise under another spelling of it ([SongMatch]). */
        private fun pick(items: List<SavedLyrics>, song: Song): SavedLyrics? {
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
        fun filter(items: List<SavedLyrics>, query: String, whose: Whose = Whose.ALL): List<SavedLyrics> {
            val words = query.lowercase().split(' ').filter { it.isNotBlank() }
            return items.filter { whose == Whose.ALL || it.auto == (whose == Whose.RECORDED) }.sortedByDescending { it.savedAt }.filter { s ->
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
    /** Texts of recordings, many at once; own texts stay as they are, even one starred a moment ago. */
    fun keepRecorded(texts: List<SavedLyrics>) = texts.forEach { t ->
        val before = items.value
        if (SavedLyrics.own(before, t.song) == null) {
            SavedLyrics.find(before, t.song)?.let { remove(it.key) }
            save(t)
        }
    }
    /** Removes the texts of recordings under [keys]; an own one stays. */
    fun dropRecorded(keys: Set<String>) = items.value.filter { it.auto && it.key in keys }.forEach { remove(it.key) }
}

/** One JSON file in the app's private storage; small (text only), read once at start. */
class FileSavedLyricsLibrary(private val file: File) : SavedLyricsLibrary {
    private val json = Json { ignoreUnknownKeys = true }
    private val _items = MutableStateFlow(load())
    override val items: StateFlow<List<SavedLyrics>> = _items.asStateFlow()

    @Synchronized override fun save(item: SavedLyrics) = write(_items.value.filter { it.key != item.key } + item)

    @Synchronized override fun remove(key: String) = write(_items.value.filter { it.key != key })

    @Synchronized override fun keepRecorded(texts: List<SavedLyrics>) = write(SavedLyrics.withRecorded(_items.value, texts))

    @Synchronized override fun dropRecorded(keys: Set<String>) = write(_items.value.filter { !it.auto || it.key !in keys })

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
