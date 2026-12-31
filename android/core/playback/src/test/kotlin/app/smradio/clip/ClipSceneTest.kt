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

    @Test fun `the words have a place of their own in every look`() {
        val seen = SungLines(listOf(0L to "one", 3_000L to "two")).at(0)
        for (look in ClipLook.entries) {
            val scene = ClipScene(look, words = true)
            val a = scene.lines!!
            val inside = scene.frame ?: scene.panel!!
            assertTrue("$look", a.left >= inside.left + 3 && a.right <= inside.right - 3 && a.top > inside.top && a.bottom < inside.bottom)
            val order = scene.at(0f, full, 0f, seen)
            assertEquals(listOf(Sprite.Words(a, seen.single().card, 1f)), order.those<Sprite.Words>())
            assertEquals("the lines of the screen are over them", Sprite.Still(Layer.FRONT), order.last())
            // the player on the sand and the wheel stay where they were
            val before = ClipScene(look)
            assertEquals(before.at(0f, full, 0f).those<Sprite.Cone>(), order.those<Sprite.Cone>())
            assertEquals(before.wheel(0f), scene.wheel(0f))
        }
        val cover = ClipScene(ClipLook.COVER, words = true)
        assertTrue("between the artist and the bars", cover.lines!!.bottom <= cover.at(0f, full, 0f).those<Sprite.Lit>().minOf { it.area.top })
        val wide = ClipScene(ClipLook.WIDE, words = true); val plain = ClipScene(ClipLook.WIDE)
        assertTrue("under the video", wide.lines!!.top >= wide.window!!.bottom)
        assertEquals("the video is as big as before", plain.window!!.height, wide.window!!.height)
        assertEquals("the frame grows up", plain.frame!!.bottom, wide.frame!!.bottom)
        val tall = ClipScene(ClipLook.TALL, words = true)
        assertEquals(ClipScene(ClipLook.TALL).window, tall.window)
        assertTrue("over the lower part of the video", tall.lines!!.top > 95 && tall.lines!!.bottom < tall.window!!.bottom)
    }

    @Test fun `only over the video the words have a shade, and only while there are any`() {
        val lines = SungLines(listOf(0L to "one", 3_000L to "two", 6_000L to ""))
        fun shade(look: ClipLook, ms: Long) = ClipScene(look, words = true).at(0f, still, 0f, lines.at(ms)).those<Sprite.Shade>()
        assertEquals(1f, shade(ClipLook.TALL, 0).single().shown)
        assertEquals("it does not blink with the lines", 1f, shade(ClipLook.TALL, 2_900).single().shown)
        assertEquals(0.5f, shade(ClipLook.TALL, 6_000 - SungLines.FADE_MS / 2).single().shown, 0.01f)
        assertTrue(shade(ClipLook.TALL, 7_000).isEmpty())
        assertTrue(shade(ClipLook.WIDE, 0).isEmpty() && shade(ClipLook.COVER, 0).isEmpty())
    }

    @Test fun `without words everything is as it was`() {
        for (look in ClipLook.entries) {
            val scene = ClipScene(look)
            assertNull(scene.lines)
            assertTrue(scene.at(0f, full, 0f, SungLines(listOf(0L to "one")).at(0)).none { it is Sprite.Words || it is Sprite.Shade })
        }
        assertEquals(Area(5f, 48f, 103f, 117f), ClipScene(ClipLook.WIDE).frame)
        assertEquals(Area(9f, 31f, 99f, 78f), ClipScene(ClipLook.COVER).panel)
        assertEquals(ClipScene.PANEL_BARS.bottom, ClipScene(ClipLook.COVER).at(0f, full, 0f).those<Sprite.Lit>()[0].area.bottom)
    }
}
