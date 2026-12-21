package app.smradio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What may run while the app is folded away: Android kills an app that uses too much CPU in the background. */
class BackgroundPolicyTest {
    @Test fun `the station check runs only while the app is on screen`() {
        assertTrue(BackgroundPolicy.healthScan(visible = true))
        assertFalse(BackgroundPolicy.healthScan(visible = false))
    }

    // in the car too (22.12): the button of the lyrics is there only when a text is found
    @Test fun `lyrics are looked up ahead only on screen`() {
        assertTrue(BackgroundPolicy.lyricsAhead(visible = true))
        assertFalse(BackgroundPolicy.lyricsAhead(visible = false))
    }

    @Test fun `the player's once-a-second tick slows down when nothing plays and nobody looks`() {
        assertEquals(1_000L, BackgroundPolicy.statsTickMs(playWhenReady = true, visible = false))
        assertEquals(1_000L, BackgroundPolicy.statsTickMs(playWhenReady = false, visible = true))
        assertEquals(10_000L, BackgroundPolicy.statsTickMs(playWhenReady = false, visible = false))
    }
}
