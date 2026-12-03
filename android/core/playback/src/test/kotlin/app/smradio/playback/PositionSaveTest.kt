package app.smradio.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A playing saved recording remembers where it is, so it resumes there after the process was killed. */
class PositionSaveTest {
    @Test fun `a playing recording is saved every five seconds`() {
        assertTrue(PositionSave.due(now = 10_000, lastSaved = 5_000, playing = true, mediaId = "rec:r1"))
        assertFalse(PositionSave.due(now = 9_000, lastSaved = 5_000, playing = true, mediaId = "rec:r1"))
    }

    @Test fun `a station has no position to save`() =
        assertFalse(PositionSave.due(now = 60_000, lastSaved = 0, playing = true, mediaId = "krrl"))

    @Test fun `nothing is saved while paused (the pause itself saved the position)`() =
        assertFalse(PositionSave.due(now = 60_000, lastSaved = 0, playing = false, mediaId = "rec:r1"))

    @Test fun `no item, nothing to save`() =
        assertFalse(PositionSave.due(now = 60_000, lastSaved = 0, playing = true, mediaId = null))
}
