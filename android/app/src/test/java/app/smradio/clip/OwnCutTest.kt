package app.smradio.clip

import org.junit.Assert.assertEquals
import org.junit.Test

/** A turned or a mirrored video stands upright. The source: its own corners, x to the right, y down. */
class OwnCutTest {
    private val all = Area(0f, 0f, 1f, 1f)
    private fun FloatArray.at(x: Float, y: Float) = Pair(this[0] * x + this[3] * y + this[6], this[1] * x + this[4] * y + this[7])
    private fun cut(degrees: Int, mirrored: Boolean = false, part: Area = all, outside: Boolean = false, matrix: FloatArray = OwnPicture.IDENTITY) = OwnCut.of(part, degrees, mirrored, matrix, outside)

    @Test fun `as it is`() {
        assertEquals(0f to 0f, cut(0).at(0f, 0f))
        assertEquals(1f to 1f, cut(0).at(1f, 1f))
    }

    @Test fun `filmed with the phone upright, stored lying`() {
        // turned clockwise by 90 the stored bottom left corner comes to the top left
        assertEquals(0f to 1f, cut(90).at(0f, 0f))
        assertEquals(0f to 0f, cut(90).at(1f, 0f))
        assertEquals(1f to 1f, cut(90).at(0f, 1f))
        assertEquals(1f to 0f, cut(270).at(0f, 0f))
        assertEquals(1f to 1f, cut(180).at(0f, 0f))
        assertEquals(1f to 1f, cut(-180).at(0f, 0f))
    }

    @Test fun `in a mirror the left is the right`() {
        assertEquals(1f to 0f, cut(0, mirrored = true).at(0f, 0f))
        assertEquals("of the upright picture, however it is stored", 0f to 0f, cut(90, mirrored = true).at(0f, 0f))
    }

    @Test fun `only the part that is seen`() {
        assertEquals(0.25f to 0f, cut(0, part = Area(0.25f, 0f, 0.75f, 1f)).at(0f, 0f))
        assertEquals(0.75f to 1f, cut(0, part = Area(0.25f, 0f, 0.75f, 1f)).at(1f, 1f))
    }

    @Test fun `a decoder counts from below and has its own margins`() {
        assertEquals(0f to 1f, cut(0, outside = true).at(0f, 0f))
        // the usual matrix: upside down
        val flip = OwnPicture.IDENTITY.copyOf().also { it[5] = -1f; it[13] = 1f }
        assertEquals(0f to 0f, cut(0, outside = true, matrix = flip).at(0f, 0f))
    }
}
