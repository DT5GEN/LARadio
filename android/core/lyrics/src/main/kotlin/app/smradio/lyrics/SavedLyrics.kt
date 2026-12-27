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

        /** [items] with the text [chosen] in place of the one of a recording. */
        fun withChosen(items: List<SavedLyrics>, chosen: SavedLyrics): List<SavedLyrics> {
            val song = SongMatch.same(chosen.song)
            return items.filter { it.key != chosen.key && !(it.auto && SongMatch.same(it.song) == song) } + chosen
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
    /** The listener has chosen this very text: it becomes own, the one of a recording of the song goes, however its name is written. */
    fun choose(item: SavedLyrics) {
        SavedLyrics.withChosen(items.value, item).let { left -> items.value.filter { it !in left }.forEach { remove(it.key) } }
        save(item)
    }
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

/**
 * One JSON file in the app's private storage; small (text only), read once at start. Texts of recordings are written
 * without the listener, so a file that could not be read is never written over: a damaged one is put aside under
 * another name, one that only failed to open waits for the next start.
 */
class FileSavedLyricsLibrary(
    private val file: File,
    private val log: (String) -> Unit = {},
    private val read: (File) -> String = { it.readText() },
    private val move: (File, File) -> Boolean = { from, to -> from.renameTo(to) },
) : SavedLyricsLibrary {
    private val json = Json { ignoreUnknownKeys = true }
    /** the file holds texts that are not in [items]; set by [load], so it stands before it */
    private var unread = false
    private val _items = MutableStateFlow(load())
    override val items: StateFlow<List<SavedLyrics>> = _items.asStateFlow()

    @Synchronized override fun save(item: SavedLyrics) = write(_items.value.filter { it.key != item.key } + item, byHand = true)

    @Synchronized override fun remove(key: String) = write(_items.value.filter { it.key != key }, byHand = true)

    @Synchronized override fun choose(item: SavedLyrics) = write(SavedLyrics.withChosen(_items.value, item), byHand = true)

    @Synchronized override fun keepRecorded(texts: List<SavedLyrics>) = write(SavedLyrics.withRecorded(_items.value, texts))

    /** The texts the listener has starred become [own]; those of the recordings on this phone stay. */
    @Synchronized fun replaceOwn(own: List<SavedLyrics>) = write(SavedLyrics.withRecorded(own.map { it.copy(auto = false) }, _items.value.filter { it.auto }), byHand = true)

    @Synchronized override fun dropRecorded(keys: Set<String>) = write(_items.value.filter { !it.auto || it.key !in keys })

    private fun write(list: List<SavedLyrics>, byHand: Boolean = false) {
        _items.value = list
        if (unread && !(byHand && putAside())) return
        try {
            file.writeTextAtomically(json.encodeToString(ListSerializer(SavedLyrics.serializer()), list))
        } catch (_: java.io.IOException) {
            // the list on screen stays; the next save writes it again
        }
    }

    private fun load(): List<SavedLyrics> {
        if (!file.isFile) return emptyList()
        val start = System.nanoTime()
        return try {
            json.decodeFromString(ListSerializer(SavedLyrics.serializer()), read(file)).also {
                log("сохранённые тексты: ${it.size}, ${file.length() / 1024} КБ, прочитаны за ${(System.nanoTime() - start) / 1_000_000} мс")
            }
        } catch (e: Throwable) {
            unread = true
            log("файл сохранённых текстов не прочитан: ${e.javaClass.simpleName}, ${file.length()} байт")
            // damaged for good; anything else (no memory, a busy disk) may be over at the next start
            if (e is IllegalArgumentException) putAside()
            emptyList()
        }
    }

    /** Moves the unread file to "….bad.json", next to the copies put aside earlier; true: its place is free. */
    private fun putAside(): Boolean {
        val copy = generateSequence(1) { it + 1 }
            .map { n -> File(file.parentFile, "${file.nameWithoutExtension}.bad${if (n == 1) "" else "$n"}.${file.extension}") }
            .first { !it.exists() }
        val moved = try { move(file, copy) } catch (_: Exception) { false }
        if (moved) unread = false
        log(if (moved) "файл сохранённых текстов отложен: ${copy.name}" else "файл сохранённых текстов не отложить, он остаётся как есть, новое не записывается")
        return moved
    }
}
