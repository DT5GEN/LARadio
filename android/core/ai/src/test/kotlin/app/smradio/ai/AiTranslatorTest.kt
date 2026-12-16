package app.smradio.ai

import app.smradio.lyrics.Translator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Several paragraphs translated in one request: joined with a marker line and split back. */
class AiTranslatorTest {
    @Test fun `paragraphs are joined with the marker and split back in order`() {
        val joined = AiTranslator.join(listOf("a\nb", "c"))
        assertEquals("a\nb\n${AiTranslator.MARK}\nc", joined)
        assertEquals(listOf("А\nБ", "В"), AiTranslator.split("А\nБ\n${AiTranslator.MARK}\nВ", 2))
    }

    @Test fun `a lost marker means the answer cannot be trusted`() =
        assertNull(AiTranslator.split("А\nБ\nВ", 2))

    @Test fun `stray blank lines and quotes around the answer are dropped`() =
        assertEquals(listOf("А", "В"), AiTranslator.split("```\nА\n\n ${AiTranslator.MARK} \nВ\n```", 2))

    private val requests = mutableListOf<Pair<String, String>>()
    private var reply = "А\nБ\n${AiTranslator.MARK}\nВ"
    private val ai = object : AiAsk {
        override suspend fun ask(profile: AiProfile, system: String, user: String, deep: Boolean): AiAnswer {
            requests += system to user
            return AiAnswer(reply)
        }
    }
    private var profiles = listOf(AiProfile("o", "OpenRouter", AiKinds.OPENROUTER, "https://o", "k", "free"))
    private val translator = AiTranslator({ profiles }, ai)

    @Test fun `the whole song goes in one request and comes back paragraph by paragraph`() {
        val out = runBlocking { translator.translateMany(listOf("a\nb", "c"), "ru") }
        assertEquals(listOf("А\nБ", "В"), out)
        assertEquals(1, requests.size)
        assertEquals(AiTranslator.join(listOf("a\nb", "c")), requests.single().second)
        assertTrue(requests.single().first.contains("into Russian"))
    }

    @Test fun `one paragraph is the same request with one part`() {
        reply = "Привет"
        assertEquals("Привет", runBlocking { translator.translate("Hello", "ru") })
    }

    @Test fun `an answer that lost the marks is an error, not a wrong translation`() {
        reply = "А Б В"
        try {
            runBlocking { translator.translateMany(listOf("a", "b"), "ru") }
            fail("an error was expected")
        } catch (_: java.io.IOException) {
        }
    }

    @Test fun `the AI translation is offered only with a connected service`() {
        assertTrue(translator.ready)
        profiles = emptyList()
        assertFalse(translator.ready)
    }

    @Test fun `the switch on the lyrics page picks the phone or the AI service`() {
        val device = object : Translator {
            override suspend fun translate(text: String, to: String) = "phone:$text"
        }
        val aiSide = object : Translator {
            override suspend fun translate(text: String, to: String) = "ai:$text"
            override suspend fun translateMany(texts: List<String>, to: String) = texts.map { "ai-all:$it" }
        }
        var useAi = false
        val switching = SwitchingTranslator(device, aiSide) { useAi }
        assertEquals("phone:x", runBlocking { switching.translate("x", "ru") })
        assertEquals(listOf("phone:x", "phone:y"), runBlocking { switching.translateMany(listOf("x", "y"), "ru") })
        useAi = true
        assertEquals("ai:x", runBlocking { switching.translate("x", "ru") })
        assertEquals(listOf("ai-all:x"), runBlocking { switching.translateMany(listOf("x"), "ru") })
    }
}
