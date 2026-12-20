package app.smradio.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** The connected services and the saved answers: one JSON file each, on the phone only. */
class AiStoresTest {
    private val dir = Files.createTempDirectory("ai").toFile()
    private val profile = AiProfile("c", "Claude", AiKinds.CLAUDE, "https://api.anthropic.com/v1", "key", "haiku", deepModel = "sonnet", route = AiRoutes.DIRECT_ONLY)

    @Test fun `connected services are there again after a restart`() {
        val file = File(dir, "ai.json")
        FileAiConfigStore(file).save(AiConfig(listOf(profile), autoOpen = true))
        assertEquals(AiConfig(listOf(profile), autoOpen = true), FileAiConfigStore(file).config.value)
    }

    @Test fun `no file or a broken one means no services`() {
        assertEquals(AiConfig(), FileAiConfigStore(File(dir, "none.json")).config.value)
        val broken = File(dir, "broken.json").apply { writeText("[1,") }
        assertEquals(AiConfig(), FileAiConfigStore(broken).config.value)
    }

    @Test fun `a failed save keeps the services on screen`() {
        val store = FileAiConfigStore(blockedFile())
        store.save(AiConfig(listOf(profile)))
        assertEquals(listOf(profile), store.config.value.profiles)
    }

    @Test fun `a saved answer opens again after a restart`() {
        val file = File(dir, "song-notes.json")
        val note = SongNote("about rain", listOf(AiSource("Interview", "https://example.org")), "Claude", "sonnet", 7L)
        FileSongNotes(file).put("umbrella|deep|ru", note)
        val again = FileSongNotes(file)
        assertEquals(note, again.get("umbrella|deep|ru"))
        assertNull(again.get("umbrella|gist|ru"))
    }

    @Test fun `a broken notes file starts empty and a failed save keeps the answer in memory`() {
        val broken = File(dir, "notes-broken.json").apply { writeText("{\"x\":") }
        assertNull(FileSongNotes(broken).get("x"))
        val notes = FileSongNotes(blockedFile())
        notes.put("k", SongNote("text"))
        assertEquals("text", notes.get("k")?.text)
    }

    @Test fun `the deep model falls back to the main one`() {
        assertEquals("sonnet", profile.deep)
        assertEquals("haiku", profile.copy(deepModel = " ").deep)
    }

    @Test fun `an unknown kind of service is treated as OpenAI-compatible, Claude has its own API`() {
        assertEquals(AiKinds.OPENAI, AiKinds.of("nope").id)
        assertEquals(AiKinds.ZAI, AiKinds.of(AiKinds.ZAI).id)
        assertEquals(AiKinds.GEMINI, AiKinds.of(AiKinds.GEMINI).id)
        // every service but "any server" has its own page with keys and works without typing anything but the key
        for (k in AiKinds.ALL.filter { it.id != AiKinds.OPENAI }) {
            assertEquals(k.id, true, k.keyPage.startsWith("https://") && k.baseUrl.startsWith("https://") && k.model.isNotBlank())
        }
        assertEquals(true, AiKinds.anthropic(profile))
        assertEquals(false, AiKinds.anthropic(profile.copy(kind = AiKinds.OPENAI)))
    }

    /** a folder where the file should be: every write fails */
    private fun blockedFile() = File(dir, "blocked-${System.nanoTime()}").apply { mkdirs(); File(this, "inside").writeText("x") }
}
