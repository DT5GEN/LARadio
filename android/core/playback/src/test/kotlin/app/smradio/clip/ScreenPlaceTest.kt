package app.smradio.clip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** One picture that could not be shown is not the end of the screen: its place is still there (D-261). */
class ScreenPlaceTest {
    private val dropped = ArrayList<String>()
    private var made = 0
    private var works = true
    private val screen = ScreenPlace<String, String>({ place -> if (works) "$place-${++made}" else error("not now") }, dropped::add)

    @Test fun `what could not be shown is made anew after a moment, on the same place`() {
        screen.put("a", 0)
        assertEquals("a-1", screen.at(10))
        screen.lost(1_000)
        assertEquals(listOf("a-1"), dropped)
        assertNull(screen.at(1_000 + ScreenPlace.AGAIN_MS - 1))
        assertEquals("a-2", screen.at(1_000 + ScreenPlace.AGAIN_MS))
        assertEquals("a-2", screen.at(5_000))
    }

    @Test fun `it is tried again and again, not at every picture`() {
        works = false
        screen.put("a", 0)
        assertNull(screen.at(ScreenPlace.AGAIN_MS))
        works = true
        assertNull(screen.at(ScreenPlace.AGAIN_MS * 2 - 1))
        assertEquals("a-1", screen.at(ScreenPlace.AGAIN_MS * 2))
    }

    @Test fun `a place that is gone is never drawn on again`() {
        screen.put("a", 0)
        screen.put(null, 10)
        assertEquals(listOf("a-1"), dropped)
        assertNull(screen.at(100_000))
        screen.put("b", 100_000)
        assertEquals("b-2", screen.at(100_000))
        screen.lost(100_010)
        screen.put(null, 100_020)
        assertNull(screen.at(200_000))
        assertEquals(listOf("a-1", "b-2"), dropped)
    }
}
