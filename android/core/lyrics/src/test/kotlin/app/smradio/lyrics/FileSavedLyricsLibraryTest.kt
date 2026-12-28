package app.smradio.lyrics

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Starred lyrics in one JSON file on the phone: what survives a restart and what a broken file does. */
class FileSavedLyricsLibraryTest {
    private val dir = Files.createTempDirectory("saved").toFile()
    private val file = File(dir, "saved_lyrics.json")

    private fun saved(title: String, at: Long) = SavedLyrics.of(
        Song("Rihanna", title), Lyrics(listOf(LrcLine(1_000, "line of $title")), "text of $title", false), now = at,
    )

    @Test fun `starred lyrics are there again after a restart`() {
        FileSavedLyricsLibrary(file).save(saved("Umbrella", 100))
        val again = FileSavedLyricsLibrary(file).items.value.single()
        assertEquals(Song("Rihanna", "Umbrella"), again.song)
        assertEquals(listOf(LrcLine(1_000, "line of Umbrella")), again.lyrics.lines)
        assertEquals("text of Umbrella", again.lyrics.plain)
        assertEquals(100L, again.savedAt)
    }

    @Test fun `the same song starred again replaces the old copy`() {
        val library = FileSavedLyricsLibrary(file)
        library.save(saved("Umbrella", 100))
        library.save(saved("Umbrella", 200))
        assertEquals(listOf(200L), library.items.value.map { it.savedAt })
    }

    @Test fun `removed lyrics stay removed after a restart`() {
        val library = FileSavedLyricsLibrary(file)
        library.save(saved("Umbrella", 100))
        library.save(saved("Diamonds", 200))
        library.remove(SavedLyrics.keyOf("Rihanna", "Umbrella"))
        assertEquals(listOf("Diamonds"), FileSavedLyricsLibrary(file).items.value.map { it.title })
    }

    @Test fun `texts saved by an earlier version are the listener's own`() {
        file.writeText("""[{"key":"rihanna|umbrella","artist":"Rihanna","title":"Umbrella","plain":"Ella","savedAt":5}]""")
        assertEquals(false, FileSavedLyricsLibrary(file).items.value.single().auto)
    }

    @Test fun `texts of recordings come many at once and survive a restart, own ones are not touched`() {
        val library = FileSavedLyricsLibrary(file)
        library.save(saved("Umbrella", 100))
        library.keepRecorded(listOf(saved("Umbrella", 500), saved("Diamonds", 500), saved("Work", 500)).map { it.copy(auto = true) })
        library.dropRecorded(setOf(SavedLyrics.keyOf("Rihanna", "Umbrella"), SavedLyrics.keyOf("Rihanna", "Work")))
        val again = FileSavedLyricsLibrary(file).items.value
        assertEquals(listOf("Umbrella" to false, "Diamonds" to true), again.map { it.title to it.auto })
        assertEquals(100L, again.first().savedAt)
    }

    @Test fun `texts of a copy replace the own ones, those of the recordings stay`() {
        val library = FileSavedLyricsLibrary(file)
        library.save(saved("Umbrella", 100))
        library.keepRecorded(listOf(saved("Work", 500), saved("Diamonds", 500)).map { it.copy(auto = true) })
        library.replaceOwn(listOf(saved("Diamonds", 300), saved("Stay", 200)))
        val again = FileSavedLyricsLibrary(file).items.value.associate { it.title to it.auto }
        assertEquals(mapOf("Diamonds" to false, "Stay" to false, "Work" to true), again)
    }

    @Test fun `a library that knows only save and remove treats texts of recordings the same way`() {
        val library = object : SavedLyricsLibrary {
            override val items = kotlinx.coroutines.flow.MutableStateFlow<List<SavedLyrics>>(emptyList())
            override fun save(item: SavedLyrics) { items.value += item }
            override fun remove(key: String) { items.value = items.value.filter { it.key != key } }
        }
        library.save(saved("Umbrella", 100))
        val auto = saved("Work", 1).copy(auto = true)
        library.keepRecorded(listOf(saved("Umbrella", 500).copy(auto = true), auto))
        library.keepRecorded(listOf(auto.copy(savedAt = 2)))
        assertEquals(listOf(100L, 2L), library.items.value.map { it.savedAt })
        library.dropRecorded(library.items.value.map { it.key }.toSet())
        assertEquals(listOf("Umbrella"), library.items.value.map { it.title })
        library.keepRecorded(listOf(auto))
        library.choose(auto.copy(key = "rihanna & drake|work", artist = "Rihanna & Drake", auto = false))
        assertEquals(listOf("Rihanna" to "Umbrella", "Rihanna & Drake" to "Work"), library.items.value.map { it.artist to it.title })
    }

    @Test fun `no file yet means no starred lyrics`() = assertTrue(FileSavedLyricsLibrary(file).items.value.isEmpty())

    @Test fun `a broken file is read as empty instead of crashing the screen`() {
        file.writeText("{ not json")
        assertTrue(FileSavedLyricsLibrary(file).items.value.isEmpty())
    }

    private val bad = File(dir, "saved_lyrics.bad.json")
    private val damaged = """[{"key":"rihanna|umbrella","artist":"Rih"""
    private val auto get() = listOf(saved("Work", 1).copy(auto = true))

    @Test fun `a damaged file is put aside before anything is written, and the log says so`() {
        file.writeText(damaged)
        val log = mutableListOf<String>()
        FileSavedLyricsLibrary(file, log::add).keepRecorded(auto)
        assertEquals(damaged, bad.readText())
        assertTrue("$log", log.any { "saved_lyrics.bad.json" in it })
        assertEquals(listOf("Work"), FileSavedLyricsLibrary(file).items.value.map { it.title })
    }

    @Test fun `a copy put aside earlier is not overwritten`() {
        bad.writeText("first")
        file.writeText(damaged)
        FileSavedLyricsLibrary(file).keepRecorded(auto)
        assertEquals("first", bad.readText())
        assertEquals(damaged, File(dir, "saved_lyrics.bad2.json").readText())
    }

    @Test fun `a damaged file that cannot be put aside is never overwritten`() {
        file.writeText(damaged)
        val library = FileSavedLyricsLibrary(file, move = { _, _ -> false })
        library.keepRecorded(auto)
        library.dropRecorded(setOf(auto.single().key))
        library.save(saved("Umbrella", 100))
        assertEquals(damaged, file.readText())
        assertEquals("on the screen until the restart", listOf("Umbrella"), library.items.value.map { it.title })
    }

    @Test fun `a file that only failed to open stays in place, a star puts it aside first`() {
        file.writeText(damaged)
        val library = FileSavedLyricsLibrary(file, read = { throw java.io.IOException("busy") })
        library.keepRecorded(auto)
        assertEquals(damaged, file.readText())
        assertTrue(!bad.exists())
        library.save(saved("Umbrella", 100))
        assertEquals(damaged, bad.readText())
        assertEquals(setOf("Work", "Umbrella"), FileSavedLyricsLibrary(file).items.value.map { it.title }.toSet())
    }

    @Test fun `a chosen text takes the place of the one of a recording under another spelling`() {
        val library = FileSavedLyricsLibrary(file)
        library.keepRecorded(listOf(saved("Umbrella", 1).copy(key = "rihanna & jay-z|umbrella", artist = "Rihanna & Jay-Z", auto = true)) + auto)
        library.choose(saved("Umbrella", 5))
        assertEquals(setOf("Umbrella" to false, "Work" to true), FileSavedLyricsLibrary(file).items.value.map { it.title to it.auto }.toSet())
    }

    @Test fun `when the file cannot be written the list on screen stays`() {
        val blocked = File(dir, "blocked").apply { mkdirs(); File(this, "inside").writeText("x") }
        val library = FileSavedLyricsLibrary(blocked)
        library.save(saved("Umbrella", 100))
        assertEquals(listOf("Umbrella"), library.items.value.map { it.title })
    }

    @Test fun `several paragraphs are translated one by one unless the service does them at once`() {
        val oneByOne = object : Translator {
            override suspend fun translate(text: String, to: String) = "$to:$text"
        }
        assertEquals(listOf("ru:a", "ru:b"), runBlocking { oneByOne.translateMany(listOf("a", "b"), "ru") })
    }
}
