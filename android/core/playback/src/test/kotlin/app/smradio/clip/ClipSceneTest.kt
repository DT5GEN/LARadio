package app.smradio.clip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipSceneTest {
    private val still = FloatArray(SoundMotion.BARS)
    private val full = FloatArray(SoundMotion.BARS) { 1f }
    private inline fun <reified T : Sprite> List<Sprite>.those() = filterIsInstance<T>()

    @Test fun `the wheel turns by itself, seven degrees a second`() {
        val scene = ClipScene(ClipLook.COVER)
        assertEquals(0f, scene.wheel(0f).degrees)
        assertEquals(70f, scene.wheel(10f).degrees)
        assertEquals(10f, scene.wheel(370f / 7).degrees, 0.01f)
        assertEquals("the sound does not matter", scene.at(3f, still, 0f).those<Sprite.Wheel>(), scene.at(3f, full, 1f).those<Sprite.Wheel>())
    }

    @Test fun `the middle of a speaker goes further than its rings`() {
        val scene = ClipScene(ClipLook.TALL)
        val rest = scene.at(0f, still, 0f).those<Sprite.Cone>()
        val beat = scene.at(0f, still, 1f).those<Sprite.Cone>()
        assertEquals(6, rest.size)
        rest.forEach { assertEquals(1f, it.scale) }
        for (first in listOf(0, 3)) {
            assertTrue(beat[first + 2].scale > beat[first + 1].scale && beat[first + 1].scale > beat[first].scale)
            assertTrue("does not go over the rim", beat[first].scale * ClipScene.CONES[first].part < 0.95f)
        }
    }

    @Test fun `big bars are lit from below, only beside the song`() {
        val bars = FloatArray(SoundMotion.BARS).also { it[0] = 1f; it[21] = 0.34f; it[5] = 0.01f }
        val lit = ClipScene(ClipLook.COVER).at(0f, bars, 0f).those<Sprite.Lit>()
        assertEquals(2, lit.size)
        assertEquals(ClipScene.PANEL_BARS.top, lit[0].area.top)
        assertEquals(67f, lit[1].area.bottom)
        assertEquals("three of nine", 63f, lit[1].area.top)
        assertTrue(lit[1].area.right <= ClipScene.PANEL_BARS.right)
        assertTrue(ClipScene(ClipLook.TALL).at(0f, bars, 0f).those<Sprite.Lit>().isEmpty())
    }

    @Test fun `the small bars grow up from where they stand`() {
        val scene = ClipScene(ClipLook.WIDE)
        val low = scene.at(0f, still, 0f).those<Sprite.Stick>()
        val high = scene.at(0f, full, 0f).those<Sprite.Stick>()
        assertEquals(5, low.size)
        for (i in 0 until 5) { assertEquals(low[i].y1, high[i].y1); assertTrue(high[i].y2 < low[i].y2 - 3) }
    }

    @Test fun `the video lies behind its frame and before the wheel`() {
        val order = ClipScene(ClipLook.TALL).at(0f, still, 0f)
        val video = order.indexOfFirst { it is Sprite.Video }
        assertTrue(order.indexOfFirst { it is Sprite.Wheel } < video && video < order.indexOf(Sprite.Still(Layer.BODY)))
        assertEquals(Sprite.Still(Layer.BACK), order.first())
        assertEquals(Sprite.Still(Layer.FRONT), order.last())
        assertTrue(ClipScene(ClipLook.COVER).at(0f, still, 0f).none { it is Sprite.Video })
        assertNull(ClipScene(ClipLook.COVER).window)
    }

    @Test fun `without a song nothing is left under the video`() {
        for (look in listOf(ClipLook.TALL, ClipLook.WIDE)) {
            val with = ClipScene(look); val without = ClipScene(look, song = false)
            assertEquals(with.window, without.window)
            assertEquals(10f, with.frame!!.bottom - without.frame!!.bottom)
        }
        assertTrue("the name is above what Instagram covers", ClipScene(ClipLook.TALL).frame!!.bottom < 160)
    }

    @Test fun `the player on the sand is pressed`() {
        val scene = ClipScene(ClipLook.TALL)
        assertTrue(scene.onPlayer(54f, 175f))
        assertFalse(scene.onPlayer(54f, 80f))
        assertFalse(scene.onPlayer(5f, 175f))
    }
}
