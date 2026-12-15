package app.smradio.ai

import app.smradio.lyrics.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "The meaning of the song" and "the detailed analysis" asked from the connected services. */
class AiSongExplainerTest {
    private class Asked(val profile: String, val system: String, val user: String, val deep: Boolean)

    private val asked = mutableListOf<Asked>()
    private val ai = object : AiAsk {
        override suspend fun ask(profile: AiProfile, system: String, user: String, deep: Boolean): AiAnswer {
            asked += Asked(profile.id, system, user, deep)
            if (profile.id == "down") throw java.io.IOException("busy")
            return AiAnswer("answer of ${profile.id}", listOf(AiSource("Interview", "https://example.org/i")))
        }
    }
    private val cheap = AiProfile("z", "Z.ai", AiKinds.ZAI, "https://z", "k", "glm-flash", deepModel = "glm-deep")
    private val noDeep = AiProfile("o", "OpenRouter", AiKinds.OPENROUTER, "https://o", "k", "free")
    private var profiles = listOf(cheap)
    private val explainer = AiSongExplainer({ profiles }, ai, now = { 42L })
    private val song = Song("Rihanna", "Umbrella")

    private fun explain(kind: SongPrompts.Kind, lyrics: String? = "You have my heart") =
        runBlocking { explainer.explain(kind, song, lyrics, "ru") }

    @Test fun `the meaning is asked without a web search and kept with who answered`() {
        val note = explain(SongPrompts.Kind.GIST)
        assertFalse(asked.single().deep)
        assertEquals(SongNote("answer of z", listOf(AiSource("Interview", "https://example.org/i")), "Z.ai", "glm-flash", 42L), note)
    }

    @Test fun `the detailed analysis uses the deep model and the search`() {
        val note = explain(SongPrompts.Kind.DEEP)
        assertTrue(asked.single().deep)
        assertEquals("glm-deep", note.model)
    }

    @Test fun `without a deep model the analysis names the main one`() {
        profiles = listOf(noDeep)
        assertEquals("free", explain(SongPrompts.Kind.DEEP).model)
    }

    @Test fun `the prompts carry the language, the song and its lyrics`() {
        explain(SongPrompts.Kind.GIST)
        assertTrue(asked.single().system.contains("Russian"))
        assertTrue(asked.single().user.contains("\"Umbrella\" by Rihanna"))
        assertTrue(asked.single().user.contains("You have my heart"))
    }

    @Test fun `a service that does not answer is skipped`() {
        profiles = listOf(cheap.copy(id = "down", name = "Down"), noDeep)
        val note = explain(SongPrompts.Kind.GIST)
        assertEquals(listOf("down", "o"), asked.map { it.profile })
        assertEquals("OpenRouter", note.service)
    }

    @Test fun `without connected services the buttons are not ready`() {
        assertTrue(explainer.ready)
        profiles = emptyList()
        assertFalse(explainer.ready)
    }
}
