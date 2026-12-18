package app.smradio.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The controls of the landscape lyrics page hide 4 s after the last touch and come back on a touch (INBOX-5). */
class AutoHideTest {
    private val hide = AutoHide()

    @Test fun `the controls show at first and hide 4 s later`() {
        assertTrue(hide.tick(1_000, hold = false))
        assertTrue(hide.tick(4_999, hold = false))
        assertFalse(hide.tick(5_000, hold = false))
    }

    @Test fun `a touch on hidden controls only brings them back`() {
        hide.tick(0, hold = false)
        hide.tick(4_000, hold = false)
        assertTrue("the tap must not reach the text", hide.down(6_000))
        assertTrue(hide.shown)
        hide.up(6_100)
        assertTrue(hide.tick(10_099, hold = false))
        assertFalse(hide.tick(10_100, hold = false))
    }

    @Test fun `a touch on shown controls is an ordinary tap`() {
        hide.tick(0, hold = false)
        assertFalse(hide.down(1_000))
    }

    @Test fun `a finger on the screen keeps them`() {
        hide.tick(0, hold = false)
        hide.down(1_000)
        assertTrue(hide.tick(20_000, hold = false))
        hide.up(20_000)
        assertTrue(hide.tick(23_999, hold = false))
        assertFalse(hide.tick(24_000, hold = false))
    }

    @Test fun `scrolling counts as touching`() {
        hide.tick(0, hold = false)
        hide.down(1_000)
        hide.moved(3_000)
        hide.up(3_500)
        assertTrue(hide.tick(7_499, hold = false))
        assertFalse(hide.tick(7_500, hold = false))
    }

    @Test fun `the translation, a note or the shift keep them, and the 4 s count from the end of it`() {
        hide.tick(0, hold = false)
        assertTrue(hide.tick(30_000, hold = true))
        assertTrue(hide.tick(33_999, hold = false))
        assertFalse(hide.tick(34_000, hold = false))
    }

    @Test fun `the translation brings hidden controls back`() {
        hide.tick(0, hold = false)
        hide.tick(4_000, hold = false)
        assertTrue(hide.tick(5_000, hold = true))
    }
}
