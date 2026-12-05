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
}
