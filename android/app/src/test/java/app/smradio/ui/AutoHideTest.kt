package app.smradio.ui

import app.smradio.ui.LyricsControls.ALL
import app.smradio.ui.LyricsControls.NONE
import app.smradio.ui.LyricsControls.SHIFT
import org.junit.Assert.assertEquals
import org.junit.Test

/** The landscape lyrics page: a tap on a line shows only the timing row, scrolling shows everything, 4 s hide it (INBOX-11). */
class AutoHideTest {
    private val hide = AutoHide()

    private fun tap(atMs: Long) {
        hide.down(atMs)
        hide.up(atMs)
        hide.tapped(atMs)
    }

    private fun hidden() {
        hide.tick(0, hold = false)
        assertEquals(NONE, hide.tick(4_000, hold = false))
    }

    @Test fun `everything shows at first and hides 4 s later`() {
        assertEquals(ALL, hide.tick(1_000, hold = false))
        assertEquals(ALL, hide.tick(4_999, hold = false))
        assertEquals(NONE, hide.tick(5_000, hold = false))
    }

    @Test fun `a tap on a line shows only the timing row for 4 s`() {
        hidden()
        tap(6_000)
        assertEquals(SHIFT, hide.level)
        assertEquals(SHIFT, hide.tick(9_999, hold = false))
        assertEquals(NONE, hide.tick(10_000, hold = false))
    }

    @Test fun `pressing the timing buttons keeps the row and brings nothing else`() {
        hidden()
        tap(6_000)
        hide.down(9_000)
        hide.up(9_100)
        assertEquals(SHIFT, hide.tick(13_099, hold = false))
        assertEquals(NONE, hide.tick(13_100, hold = false))
    }

    @Test fun `a tap while everything shows takes nothing away`() {
        hide.tick(0, hold = false)
        tap(3_000)
        assertEquals(ALL, hide.tick(6_999, hold = false))
        assertEquals(NONE, hide.tick(7_000, hold = false))
    }

    @Test fun `scrolling shows everything until 4 s after its end`() {
        hidden()
        hide.down(6_000)
        assertEquals("a finger alone shows nothing", NONE, hide.tick(6_050, hold = false))
        hide.scrolled(6_100)
        assertEquals(ALL, hide.level)
        hide.up(6_500)
        // the text still runs after the finger has left
        hide.scrolled(7_500)
        assertEquals(ALL, hide.tick(11_499, hold = false))
        assertEquals(NONE, hide.tick(11_500, hold = false))
    }

    @Test fun `scrolling after a tap adds the rest of the controls`() {
        hidden()
        tap(6_000)
        hide.scrolled(7_000)
        assertEquals(ALL, hide.tick(7_100, hold = false))
    }

    @Test fun `a finger on the screen keeps what shows`() {
        hide.tick(0, hold = false)
        hide.down(1_000)
        assertEquals(ALL, hide.tick(20_000, hold = false))
        hide.up(20_000)
        assertEquals(ALL, hide.tick(23_999, hold = false))
        assertEquals(NONE, hide.tick(24_000, hold = false))
    }

    @Test fun `the translation, a note or listening keep everything, and the 4 s count from the end of it`() {
        hide.tick(0, hold = false)
        assertEquals(ALL, hide.tick(30_000, hold = true))
        assertEquals(ALL, hide.tick(33_999, hold = false))
        assertEquals(NONE, hide.tick(34_000, hold = false))
    }

    @Test fun `the translation brings hidden controls back`() {
        hidden()
        assertEquals(ALL, hide.tick(5_000, hold = true))
    }
}
