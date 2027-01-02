package app.smradio.clip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The numbers of the attributes are given by us, not by the driver: on a Huawei the lamps were red squares. */
class ShaderTextTest {
    private fun attributes(vertex: String) = Regex("attribute (\\w+) (\\w+);").findAll(vertex).map { it.groupValues[2] to it.groupValues[1] }.toList()

    @Test fun `the small pictures are written in the very attributes the shader reads`() {
        val said = attributes(ClipPainter.MANY)
        assertEquals(ClipPainter.PARTS.map { it.name to "vec${it.size}" }, said)
        // one after the other, without a hole
        assertEquals(ClipPainter.PARTS.runningFold(0) { at, p -> at + p.size }, ClipPainter.PARTS.map { it.from } + ClipPainter.NUMBERS)
    }

    @Test fun `the others have only the corner`() = assertEquals(listOf("at" to "vec2"), attributes(ClipPainter.VERTEX))

    @Test fun `no shader asks for a precision the processor may not have`() {
        for (text in listOf(ClipPainter.MANY_COLORS, ClipPainter.PICTURE, ClipPainter.LINE)) assertTrue(text, "precision" !in text)
        assertTrue(ClipPainter.FINE.startsWith("#ifdef GL_FRAGMENT_PRECISION_HIGH"))
    }
}
