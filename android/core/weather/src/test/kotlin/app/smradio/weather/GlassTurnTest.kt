package app.smradio.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The water lies on the glass of the phone; the screen turns over it. */
class GlassTurnTest {
    private val w = 384f
    private val h = 832f
    private val turns = (0..3).map { r -> if (r % 2 == 0) GlassTurn.of(r, w, h) else GlassTurn.of(r, h, w) }

    @Test fun `the glass is the same in all four turns of the screen`() {
        for (t in turns) assertEquals("${t.rotation}", w to h, t.w to t.h)
    }

    @Test fun `a drop keeps its place on the glass through the four turns`() {
        for (t in turns) for ((x, y) in listOf(10f to 20f, 300f to 700f)) {
            val sx = t.screenX(x, y); val sy = t.screenY(x, y)
            assertTrue("on the screen", sx in 0f..t.screenW && sy in 0f..t.screenH)
            assertEquals(x, t.glassX(sx, sy), 0.001f)
            assertEquals(y, t.glassY(sx, sy), 0.001f)
        }
    }

    // the corner by the camera: turned to the left it is below at the left, turned to the right above at the right
    @Test fun `the upper left corner of the phone goes where the phone is turned`() {
        fun corner(t: GlassTurn) = t.screenX(0f, 0f) to t.screenY(0f, 0f)
        assertEquals(listOf(0f to 0f, 0f to w, w to h, h to 0f), turns.map(::corner))
    }

    // what the sensor says when the phone is held upright in each of the turns
    @Test fun `down is down on the screen however the phone is held`() {
        val g = 9.81f
        val held = listOf(0f to g, g to 0f, 0f to -g, -g to 0f)
        for ((t, a) in turns.zip(held)) {
            val dx = Tilt.x(a.first); val dy = Tilt.y(a.second)
            assertEquals("${t.rotation}", 0f, t.screenDx(dx, dy), 0.01f)
            assertEquals("${t.rotation}", 1f, t.screenDy(dx, dy), 0.01f)
            assertEquals("without a sensor", dx, t.downX, 0.01f)
            assertEquals("without a sensor", dy, t.downY, 0.01f)
        }
    }

    @Test fun `ice scraped off stays scraped off at the same place after a turn`() {
        val ice = GlassWipe(w, h)
        ice.scrape(40f, 100f, 40f, 160f)
        val turned = ice.turned(turns[0], turns[1])
        assertEquals(h to w, turned.w to turned.h)
        assertEquals(1f, turned.clearAt(turns[1].screenX(40f, 130f), turns[1].screenY(40f, 130f)), 0.01f)
        assertEquals(0f, turned.clearAt(turns[1].screenX(200f, 130f), turns[1].screenY(200f, 130f)), 0.01f)
        val back = turned.turned(turns[1], turns[0])
        assertEquals(1f, back.clearAt(40f, 130f), 0.01f)
    }
}
