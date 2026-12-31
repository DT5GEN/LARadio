package app.smradio.clip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which picture of a video is seen when (D-264). */
class FramePickerTest {
    /** 30 pictures a second, [count] of them; every tenth stands by itself */
    private class Film(private val count: Int) : FramePicker.Frames {
        var place = 0
        var shown = -1
        var decoded = 0
        var seeks = 0
        private val held = HashSet<Int>()
        fun us(n: Int) = n * 1_000_000L / 30
        override fun next(alive: () -> Boolean): FramePicker.Picture? = if (place >= count) null else FramePicker.Picture(place, us(place)).also { held += place++; decoded++ }
        override fun give(id: Int, seen: Boolean) { assertTrue("given twice", held.remove(id)); if (seen) shown = id }
        override fun seek(us: Long) { assertTrue("what is held is given first", held.isEmpty()); seeks++; place = ((us * 30 / 1_000_000).toInt().coerceAtMost(count - 1) / 10) * 10 }
        fun left() = held.size
    }
    private val always = { true }

    @Test fun `one after another as time goes`() {
        val film = Film(60)
        val p = FramePicker(film)
        for (n in 0 until 60) { p.at(film.us(n) + 1_000, always); assertEquals(n, film.shown) }
        assertEquals(60, film.decoded)
        assertEquals(0, film.seeks)
    }

    @Test fun `over it stands, the first picture does not come again`() {
        val film = Film(60)
        val p = FramePicker(film)
        for (n in 0..90) p.at(n * 1_000_000L / 30, always)
        assertEquals(59, film.shown)
        assertEquals(60, film.decoded)
        assertEquals(0, film.seeks)
        p.at(0, always)
        assertEquals("asked for the beginning it is there", 0, film.shown)
    }

    @Test fun `a place far off is looked up, not walked to`() {
        val film = Film(3_000)
        val p = FramePicker(film)
        p.at(0, always)
        p.at(film.us(2_005) + 500, always)
        assertEquals(2_005, film.shown)
        assertTrue("${film.decoded}", film.decoded < 20)
        p.at(film.us(2_006) + 500, always)
        assertEquals(2_006, film.shown)
        p.at(film.us(1_003) + 500, always)
        assertEquals("back as well", 1_003, film.shown)
        p.at(film.us(9_000), always)
        assertEquals("beyond the end", 2_999, film.shown)
        assertTrue("${film.left()}", film.left() <= 1)
    }

    @Test fun `a little back the picture stays, not wanted any more it ends`() {
        val film = Film(60)
        val p = FramePicker(film)
        p.at(film.us(30), always)
        val n = film.seeks
        p.at(film.us(28), always)
        assertEquals(30, film.shown); assertEquals(n, film.seeks)
        assertFalse(FramePicker(Film(5)).at(0) { false })
    }
}
