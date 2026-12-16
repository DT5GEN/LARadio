package app.smradio.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The frost and fog picture: frost grows from the edges with the cold, fog is an even haze. */
class FrostPatternTest {
    private val w = 400f
    private val h = 800f

    @Test fun `a light frost covers the edges and leaves the middle clear`() {
        assertEquals(0f, FrostPattern.alpha(200f, 400f, w, h, frost = 0.15f, fog = 0f))
        assertTrue(FrostPattern.alpha(1f, 1f, w, h, frost = 0.15f, fog = 0f) > 0.05f)
    }

    @Test fun `a hard frost reaches the middle`() =
        assertTrue(FrostPattern.alpha(200f, 400f, w, h, frost = 1f, fog = 0f) > 0.03f)

    @Test fun `no frost and no fog is clear glass`() =
        assertEquals(0f, FrostPattern.alpha(5f, 5f, w, h, frost = 0f, fog = 0f))

    @Test fun `fog mists the whole glass evenly, never opaque`() {
        val mid = FrostPattern.alpha(200f, 400f, w, h, frost = 0f, fog = 1f)
        val edge = FrostPattern.alpha(3f, 700f, w, h, frost = 0f, fog = 1f)
        assertTrue(mid > 0.2f && edge > 0.2f)
        assertTrue(mid <= FrostPattern.MAX_ALPHA && edge <= FrostPattern.MAX_ALPHA)
    }

    @Test fun `the same glass gives the same picture`() =
        assertEquals(FrostPattern.alpha(37f, 91f, w, h, 0.6f, 0.2f), FrostPattern.alpha(37f, 91f, w, h, 0.6f, 0.2f))

    @Test fun `the picture is a grid of cells, each the frost at its centre in the frost colour`() {
        val px = FrostPattern.render(cols = 4, rows = 3, cellDp = 10f, frost = 0.8f, fog = 0.3f)
        assertEquals(12, px.size)
        val cell = FrostPattern.alpha(15f, 25f, 40f, 30f, 0.8f, 0.3f)
        assertEquals(((cell * 255).toInt() shl 24) or FrostPattern.RGB, px[2 * 4 + 1])
        assertTrue(px.all { it and 0xFFFFFF == FrostPattern.RGB })
    }
}
