package app.smradio.clip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phone may stop telling when to draw: turned over behind another app it never begins again (D-261). */
class FrameBeatTest {
    private val beat = FrameBeat()

    @Test fun `while the screen beats it is drawn thirty times a second, the timer has nothing to do`() {
        // 120 beats a second
        val drawn = (0 until 120).count { beat.vsync(1_000 + it * 1_000L / 120) }
        assertEquals(30, drawn)
        assertFalse(beat.timer(1_995))
        assertEquals(FrameBeat.SILENT_MS, beat.nextMs(1_995))
    }

    @Test fun `when the beat is lost the timer draws as often`() {
        beat.vsync(1_000)
        assertFalse(beat.timer(1_000 + FrameBeat.SILENT_MS - 1))
        var now = 1_000 + FrameBeat.SILENT_MS
        var drawn = 0
        while (now < 2_250) { if (beat.timer(now)) drawn++; now += beat.nextMs(now) }
        assertTrue("$drawn", drawn in 29..31)
        // it beats again
        assertTrue(beat.vsync(3_000))
        assertFalse(beat.timer(3_033))
        assertEquals(FrameBeat.SILENT_MS, beat.nextMs(3_033))
    }

    @Test fun `nothing is drawn by the timer while another app is in front`() {
        beat.vsync(1_000)
        beat.seen = false
        assertFalse(beat.timer(5_000))
        assertEquals(FrameBeat.SILENT_MS, beat.nextMs(5_000))
        beat.seen = true
        assertTrue(beat.timer(5_250))
    }
}
