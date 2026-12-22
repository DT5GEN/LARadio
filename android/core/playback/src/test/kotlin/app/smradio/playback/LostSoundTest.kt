package app.smradio.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A decoder that drops frames (a recording, 22.12): nine jumps of eight frames in a minute and a half. */
class LostSoundTest {
    private val lost = LostSound()
    private val jump = 208_980L

    @Test fun `the first jump is said at once, the others once a minute together`() {
        assertEquals(LostSound.Report(1, 208), lost.onJump(0, jump))
        for (s in 5..55 step 10) assertNull(lost.onJump(s * 1_000L, jump))
        assertEquals(LostSound.Report(7, 1_462), lost.onJump(61_000, jump))
    }

    @Test fun `what was not said yet is said when the song ends`() {
        lost.onJump(0, jump)
        lost.onJump(5_000, jump)
        assertEquals(LostSound.Report(1, 208), lost.flush())
        assertNull(lost.flush())
    }

    @Test fun `a jump back is a jump too`() = assertEquals(LostSound.Report(1, 208), lost.onJump(0, -jump))

    @Test fun `three jumps in half a minute are a series, one or two are not`() {
        lost.onJump(0, jump)
        assertFalse(lost.series)
        lost.onJump(20_000, jump)
        lost.onJump(40_000, jump)
        assertFalse(lost.series)
        lost.onJump(45_000, jump)
        assertTrue(lost.series)
        lost.flush()
        assertFalse(lost.series)
    }

    @Test fun `eight frames of mp3 are recognized`() {
        assertEquals(8, LostSound.frames(208, "audio/mpeg", 44_100))
        assertEquals(9, LostSound.frames(208, "audio/mp4a-latm", 44_100))
        assertNull(LostSound.frames(208, "audio/vorbis", 44_100))
        assertNull(LostSound.frames(208, "audio/mpeg", 0))
    }
}
