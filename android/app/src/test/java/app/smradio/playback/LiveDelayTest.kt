package app.smradio.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveDelayTest {
    private val bigBuffer = 600_000L

    @Test fun `a fresh stream is on air`() {
        assertEquals(0L, LiveDelay().behindMs(now = 10_000, bufferedMs = bigBuffer))
    }

    @Test fun `time spent paused counts while still paused`() {
        val d = LiveDelay()
        d.onPause(1_000)
        assertEquals(30_000L, d.behindMs(now = 31_000, bufferedMs = bigBuffer))
    }

    @Test fun `delay stays after resume`() {
        val d = LiveDelay()
        d.onPause(1_000)
        d.onResume(61_000)
        assertEquals(60_000L, d.behindMs(now = 200_000, bufferedMs = bigBuffer))
    }

    @Test fun `several pauses add up`() {
        val d = LiveDelay()
        d.onPause(0); d.onResume(20_000)
        d.onPause(50_000); d.onResume(70_000)
        assertEquals(40_000L, d.behindMs(now = 90_000, bufferedMs = bigBuffer))
    }

    @Test fun `a second pause call does not restart the count`() {
        val d = LiveDelay()
        d.onPause(1_000)
        d.onPause(9_000)
        assertEquals(10_000L, d.behindMs(now = 11_000, bufferedMs = bigBuffer))
    }

    @Test fun `delay never exceeds what the buffer holds`() {
        val d = LiveDelay()
        d.onPause(0)
        assertEquals(12_000L, d.behindMs(now = 300_000, bufferedMs = 12_000))
        assertEquals(0L, d.behindMs(now = 300_000, bufferedMs = -5))
    }

    @Test fun `reopening the stream returns to the live edge`() {
        val d = LiveDelay()
        d.onPause(0); d.onResume(90_000)
        d.onLive(now = 100_000, playing = true)
        assertEquals(0L, d.behindMs(now = 120_000, bufferedMs = bigBuffer))
    }

    @Test fun `a stream opened while paused starts counting from the opening`() {
        val d = LiveDelay()
        d.onLive(now = 5_000, playing = false)
        assertEquals(0L, d.behindMs(now = 5_000, bufferedMs = bigBuffer))
        assertEquals(15_000L, d.behindMs(now = 20_000, bufferedMs = bigBuffer))
    }

    @Test fun `clock going backwards never gives a negative delay`() {
        val d = LiveDelay()
        d.onPause(10_000)
        assertEquals(0L, d.behindMs(now = 5_000, bufferedMs = bigBuffer))
        d.onResume(5_000)
        assertEquals(0L, d.behindMs(now = 6_000, bufferedMs = bigBuffer))
    }

    @Test fun `small delays are not shown`() {
        assertFalse(LiveDelay.isBehind(0))
        assertFalse(LiveDelay.isBehind(LiveDelay.SLACK_SEC - 1))
        assertTrue(LiveDelay.isBehind(LiveDelay.SLACK_SEC))
    }

    @Test fun `label is minutes and padded seconds`() {
        assertEquals("−0:05", LiveDelay.label(5))
        assertEquals("−2:15", LiveDelay.label(135))
        assertEquals("−10:00", LiveDelay.label(600))
    }

    @Test fun `a pause longer than the buffer can hold leaves a gap that is gone for good`() {
        val d = LiveDelay()
        d.onPause(0)
        // log 02.12: paused 31 min, the "road" buffer filled up at 11:23 and the stream stopped
        val now = 31 * 60_000L
        val held = (11 * 60 + 23) * 1000L
        assertEquals(held, d.behindMs(now, held))
        assertEquals(now - held, d.missedMs(now, held))
        assertEquals(20, LiveDelay.missedMin(((now - held) / 1000).toInt()))
    }

    @Test fun `nothing is missed while the buffer holds the whole pause, or while playing`() {
        val d = LiveDelay()
        d.onPause(0)
        assertEquals(0L, d.missedMs(60_000, bigBuffer))
        d.onResume(60_000)
        assertEquals(0L, d.missedMs(2_000_000, 10_000))
    }

    @Test fun `a small gap is not worth mentioning`() {
        assertFalse(LiveDelay.isMissing(20))
        assertTrue(LiveDelay.isMissing(LiveDelay.MISSED_SLACK_SEC))
    }
}
