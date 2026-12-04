package app.smradio.playback

import org.junit.Assert.assertEquals
import org.junit.Test

/** The sleep timer fades the sound out over its last 15 s (moved out of PlaybackService, D-130). */
class SleepFadeTest {
    @Test fun `full volume until the last 15 seconds, then down to silence`() {
        assertEquals(1f, SleepFade.volume(leftMs = 60_000), 0.001f)
        assertEquals(0.5f, SleepFade.volume(leftMs = 7_500), 0.001f)
        assertEquals(0f, SleepFade.volume(leftMs = 0), 0.001f)
    }

    @Test fun `waits long while far from the end, often while fading`() {
        assertEquals(30_000L, SleepFade.nextCheckMs(leftMs = 10 * 60_000L))
        assertEquals(5_000L, SleepFade.nextCheckMs(leftMs = 20_000))
        assertEquals(250L, SleepFade.nextCheckMs(leftMs = 10_000))
    }
}
