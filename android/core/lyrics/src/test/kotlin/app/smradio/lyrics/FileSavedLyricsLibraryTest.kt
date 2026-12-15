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

    @Test fun `no file yet means no starred lyrics`() = assertTrue(FileSavedLyricsLibrary(file).items.value.isEmpty())

    @Test fun `a broken file is read as empty instead of crashing the screen`() {
        file.writeText("{ not json")
        assertTrue(FileSavedLyricsLibrary(file).items.value.isEmpty())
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
