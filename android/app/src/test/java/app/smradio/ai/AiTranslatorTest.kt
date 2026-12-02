package app.smradio.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
