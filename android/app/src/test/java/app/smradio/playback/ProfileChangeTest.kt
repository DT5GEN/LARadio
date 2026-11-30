package app.smradio.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A new buffer profile needs a new player; it must not interrupt what is playing (device log 2026-12-01 00:39). */
class ProfileChangeTest {
    @Test fun `while sound is playing the new profile waits`() =
        assertFalse(ProfileChange.applyNow(playing = true))

    @Test fun `when paused or stopped it applies at once`() =
        assertTrue(ProfileChange.applyNow(playing = false))

    @Test fun `a saved recording continues from the same second in the new player`() =
        assertEquals(83_000L, ProfileChange.startPositionMs("rec:r1", 83_000))

    @Test fun `a live station starts at the live edge`() =
        assertNull(ProfileChange.startPositionMs("krrl", 83_000))

    @Test fun `no item means no position`() = assertNull(ProfileChange.startPositionMs(null, 0))
}
