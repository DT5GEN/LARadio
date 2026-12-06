package app.smradio.skins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which photos the header shows now and where the polaroids lie. */
class HeaderLayoutTest {
    private fun photo(i: Int) = HeaderPhoto("t$i", "c$i", "u$i", "p$i", "a", "CC0")
    private val photos = (0 until 7).map(::photo)
    private val hour = 3_600_000L

    @Test fun `the same window of time shows the same photos`() =
        assertEquals(PhotoRotation.pick(photos, 3, 10 * hour, 3 * hour), PhotoRotation.pick(photos, 3, 11 * hour, 3 * hour))

    @Test fun `the next window shows the next photos`() =
        assertNotEquals(PhotoRotation.pick(photos, 3, 0, 3 * hour), PhotoRotation.pick(photos, 3, 3 * hour, 3 * hour))

    @Test fun `every photo comes round in turn`() {
        val seen = (0 until 7).flatMap { PhotoRotation.pick(photos, 3, it * 3 * hour, 3 * hour) }.toSet()
        assertEquals(photos.toSet(), seen)
    }

    @Test fun `fewer photos than places shows them all`() = assertEquals(photos.take(2), PhotoRotation.pick(photos.take(2), 3, 0, hour))

    @Test fun `no photos shows nothing`() = assertEquals(emptyList<HeaderPhoto>(), PhotoRotation.pick(emptyList<HeaderPhoto>(), 3, 0, hour))

    @Test fun `polaroids stay inside their area`() {
        for (seed in 0L until 20L) for (f in PolaroidLayout.frames(3, seed)) {
            assertTrue(f.left >= 0f && f.top >= 0f)
            assertTrue(f.left + f.size <= 1f && f.top + f.size * PolaroidLayout.HEIGHT_RATIO <= 1f)
        }
    }

    @Test fun `neighbouring polaroids lean different ways`() {
        val f = PolaroidLayout.frames(3, 5)
        assertTrue(f[0].angle * f[1].angle < 0 && f[1].angle * f[2].angle < 0)
    }

    @Test fun `the same seed lays them out the same way`() = assertEquals(PolaroidLayout.frames(3, 42), PolaroidLayout.frames(3, 42))

    @Test fun `the collage divides the whole width`() {
        val s = CollageLayout.slices(4, seed = 7)
        assertEquals(4, s.size)
        assertEquals(1f, s.sum(), 0.0001f)
        assertTrue(s.all { it > 0.15f })
    }

    @Test fun `the header look is read from settings`() {
        assertEquals(HeaderSkin.OFF, HeaderSkin.of(null))
        assertEquals(HeaderSkin.POLAROID, HeaderSkin.of("POLAROID"))
        assertEquals(HeaderSkin.OFF, HeaderSkin.of("something else"))
    }

    // user 06.12: the cards lay half on each other; spread them so the one below shows more
    @Test fun `neighbouring polaroids show well over half of the card below`() {
        val f = PolaroidLayout.frames(3, 1, aspect = 1.9f)
        assertTrue((f[1].left - f[0].left) / f[0].size >= 0.6f)
    }

    @Test fun `polaroids keep about the size they had`() =
        assertEquals(0.43f, PolaroidLayout.frames(3, 1, aspect = 1.9f).first().size, 0.01f)

    @Test fun `polaroids lean only a little, four to six degrees`() {
        for (seed in 0L until 20L) for (f in PolaroidLayout.frames(3, seed)) assertTrue(kotlin.math.abs(f.angle) in 4f..6f)
    }

    @Test fun `a wide low area makes the polaroids smaller so they fit its height`() {
        for (f in PolaroidLayout.frames(3, 9, aspect = 2.5f)) assertTrue(f.top + f.size * PolaroidLayout.HEIGHT_RATIO * 2.5f <= 1.0001f)
    }

    private val quads = CollageLayout.quads(listOf(0.3f, 0.3f, 0.4f), width = 400f, height = 100f, gap = 6f)
    private val dx = Math.tan(Math.toRadians(CollageLayout.SLANT_DEG.toDouble())).toFloat() * 50f

    @Test fun `neighbouring collage photos are a gap apart at the top and the bottom`() {
        for (i in 0 until quads.lastIndex) {
            assertEquals(6f, quads[i + 1].topLeft - quads[i].topRight, 0.001f)
            assertEquals(6f, quads[i + 1].bottomLeft - quads[i].bottomRight, 0.001f)
        }
    }

    @Test fun `the gaps lean with the top further right`() =
        assertEquals(2 * dx, quads[0].topRight - quads[0].bottomRight, 0.001f)

    @Test fun `the collage covers the whole width`() {
        assertTrue(quads.first().topLeft <= 0f && quads.first().bottomLeft <= 0f)
        assertTrue(quads.last().topRight >= 400f && quads.last().bottomRight >= 400f)
    }

    // ---- holding a photo opens it big (user 06.12: «I lived on Olive Street and want to see what is on it»)

    @Test fun `a finger on the collage finds the photo under it, along the slanted gaps`() {
        val q = CollageLayout.quads(listOf(0.25f, 0.25f, 0.25f, 0.25f), width = 400f, height = 100f, gap = 4f)
        assertEquals(0, CollageLayout.indexAt(q, 20f, 50f, 100f))
        assertEquals(3, CollageLayout.indexAt(q, 390f, 50f, 100f))
        // at the top the gap between the first two lies further right than at the bottom
        val gapTop = (q[0].topRight + q[1].topLeft) / 2
        assertEquals(0, CollageLayout.indexAt(q, gapTop - 5f, 1f, 100f))
        assertEquals(1, CollageLayout.indexAt(q, gapTop - 5f, 99f, 100f))
    }

    @Test fun `a finger in a gap finds no photo`() {
        val q = CollageLayout.quads(listOf(0.5f, 0.5f), width = 400f, height = 100f, gap = 10f)
        assertEquals(null, CollageLayout.indexAt(q, (q[0].topRight + q[1].topLeft) / 2, 0f, 100f))
    }

    @Test fun `a finger on overlapping polaroids finds the one on top`() {
        val f = listOf(PolaroidFrame(0f, 0f, 0.5f, 5f), PolaroidFrame(0.3f, 0f, 0.5f, -5f))
        assertEquals(1, PolaroidLayout.indexAt(f, 0.4f, 0.2f))
        assertEquals(0, PolaroidLayout.indexAt(f, 0.1f, 0.2f))
        assertEquals(null, PolaroidLayout.indexAt(f, 0.95f, 0.2f))
    }
}
