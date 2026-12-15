package app.smradio.playback

import app.smradio.playback.RecoveryAction.Arm
import app.smradio.playback.RecoveryAction.Disarm
import app.smradio.playback.RecoveryAction.LowerQuality
import app.smradio.playback.RecoveryAction.Open
import app.smradio.playback.RecoveryAction.Reopen
import app.smradio.playback.RecoveryAction.Stop
import app.smradio.playback.RecoveryPolicy.Status
import app.smradio.playback.RecoveryPolicy.Timer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Specification of what the player does when a live stream breaks (docs/CONCEPT.md 5.3, 5.4).
 * Written before RecoveryPolicy was extracted from PlaybackService; every case mirrors the behaviour users already rely on.
 */
class RecoveryPolicyTest {
    private val policy = RecoveryPolicy(startTimeoutMs = 10_500, stallRestartMs = 12_000)

    private fun fail(streams: Int = 3, online: Boolean = true, playing: Boolean = true) =
        policy.onStreamFailed(playing = playing, streamCount = streams, online = online)

    private fun retryDelay(actions: List<RecoveryAction>) = actions.filterIsInstance<Arm>().single { it.timer == Timer.RETRY }.delayMs

    // ---- fallback inside one station

    @Test fun `a failed stream falls back to the next stream of the station`() {
        assertTrue(Open(1) in fail())
        assertTrue(Open(2) in fail())
        assertEquals(Status.OK, policy.status)
    }

    @Test fun `opening a stream arms the start watchdog`() {
        val actions = policy.onOpened()
        assertTrue(Arm(Timer.START, 10_500) in actions)
        assertTrue(Disarm(Timer.STALL) in actions)
    }

    @Test fun `a stream that does not start in time counts as failed`() {
        assertTrue(Open(1) in policy.onStartTimeout(playing = true, ready = false, streamCount = 3, online = true))
    }

    @Test fun `start timeout after the stream became ready does nothing`() {
        assertTrue(policy.onStartTimeout(playing = true, ready = true, streamCount = 3, online = true).isEmpty())
    }

    // ---- rounds, backoff, giving up

    @Test fun `when every stream failed the player stops and retries after a short pause`() {
        fail(); fail()
        val actions = fail()
        assertTrue(Stop in actions)
        assertEquals(2_000L, retryDelay(actions))
        assertEquals(Status.RECONNECTING, policy.status)
    }

    @Test fun `the next round starts again from the preferred stream`() {
        repeat(3) { fail() }
        assertTrue(Open(0) in policy.onRetryTimer(playing = true, streamCount = 3, online = true))
    }

    @Test fun `a station that never played is marked unavailable after three rounds`() {
        repeat(2) { repeat(3) { fail() } }
        val actions = (1..3).map { fail() }.last()
        assertTrue(policy.failed)
        assertEquals(Status.OK, policy.status)
        assertTrue(actions.none { it is Arm && it.timer == Timer.RETRY })
    }

    @Test fun `a station that already played is retried forever with growing pauses`() {
        policy.onReady()
        val delays = (1..6).map { retryDelay(fail(streams = 1)) }
        assertEquals(listOf(2_000L, 4_000L, 8_000L, 15_000L, 15_000L, 15_000L), delays)
        assertFalse(policy.failed)
    }

    @Test fun `sound coming back resets rounds, status and the unavailable mark`() {
        repeat(9) { fail() }
        assertTrue(policy.failed)
        val actions = policy.onReady()
        assertFalse(policy.failed)
        assertEquals(Status.OK, policy.status)
        assertTrue(Disarm(Timer.START) in actions && Disarm(Timer.STALL) in actions)
        assertEquals(2_000L, retryDelay(fail(streams = 1)))
    }

    // ---- network

    @Test fun `without network the player waits and polls`() {
        val actions = fail(streams = 1, online = false)
        assertTrue(Stop in actions)
        assertEquals(10_000L, retryDelay(actions))
        assertEquals(Status.OFFLINE, policy.status)
    }

    @Test fun `retry while still offline keeps polling`() {
        fail(streams = 1, online = false)
        assertEquals(10_000L, retryDelay(policy.onRetryTimer(playing = true, streamCount = 1, online = false)))
    }

    @Test fun `network coming back runs the pending retry at once`() {
        fail(streams = 1, online = false)
        val actions = policy.onNetworkAvailable(playing = true, hasItem = true, buffering = false, streamCount = 1)
        assertTrue(Disarm(Timer.RETRY) in actions)
        assertTrue(Open(0) in actions)
    }

    @Test fun `network change during a stall reopens the stream`() {
        policy.onReady()
        policy.onBuffering(playing = true, autoQuality = false, now = 0)
        assertTrue(Reopen in policy.onNetworkAvailable(playing = true, hasItem = true, buffering = true, streamCount = 1, online = true))
    }

    @Test fun `network events are ignored while paused`() {
        fail(streams = 1, online = false)
        assertTrue(policy.onNetworkAvailable(playing = false, hasItem = true, buffering = false, streamCount = 1).isEmpty())
    }

    // ---- stalls

    @Test fun `buffering after the sound started arms the stall watchdog`() {
        policy.onReady()
        assertTrue(Arm(Timer.STALL, 12_000) in policy.onBuffering(playing = true, autoQuality = false, now = 0))
    }

    @Test fun `buffering before the first sound is the normal start`() {
        assertTrue(policy.onBuffering(playing = true, autoQuality = false, now = 0).isEmpty())
    }

    @Test fun `a stream stuck in buffering is reopened`() {
        policy.onReady()
        assertTrue(Reopen in policy.onStallTimeout(playing = true, buffering = true, online = true))
        assertEquals(Status.RECONNECTING, policy.status)
    }

    @Test fun `a stall without network stops and waits`() {
        policy.onReady()
        val actions = policy.onStallTimeout(playing = true, buffering = true, online = false)
        assertTrue(Stop in actions)
        assertEquals(Status.OFFLINE, policy.status)
    }

    @Test fun `two stalls within two minutes lower the automatic quality`() {
        policy.onReady()
        policy.onBuffering(playing = true, autoQuality = true, now = 0)
        assertTrue(LowerQuality in policy.onBuffering(playing = true, autoQuality = true, now = 60_000))
        assertEquals(1, policy.autoCap)
    }

    @Test fun `stalls far apart do not lower the quality`() {
        policy.onReady()
        policy.onBuffering(playing = true, autoQuality = true, now = 0)
        assertFalse(LowerQuality in policy.onBuffering(playing = true, autoQuality = true, now = 180_000))
    }

    @Test fun `a quality chosen by hand is never lowered`() {
        policy.onReady()
        policy.onBuffering(playing = true, autoQuality = false, now = 0)
        assertFalse(LowerQuality in policy.onBuffering(playing = true, autoQuality = false, now = 1_000))
    }

    @Test fun `quality steps down at most twice`() {
        policy.onReady()
        var t = 0L
        repeat(10) { policy.onBuffering(playing = true, autoQuality = true, now = t); t += 1_000 }
        assertEquals(2, policy.autoCap)
    }

    // ---- user actions

    @Test fun `pause stops every recovery timer and clears the status`() {
        fail(streams = 1, online = false)
        val actions = policy.onPaused()
        assertTrue(Timer.values().all { Disarm(it) in actions })
        assertEquals(Status.OK, policy.status)
    }

    @Test fun `failures while paused are not acted upon`() {
        val actions = fail(playing = false)
        assertTrue(actions.none { it is Open || it is Stop || it is Arm })
    }

    @Test fun `go live reopens the stream and starts the fallback order from the top`() {
        fail()
        val actions = policy.onGoLive(online = true)
        assertTrue(Reopen in actions)
        assertTrue(Open(1) in fail())
    }

    @Test fun `a new station starts with a clean state`() {
        repeat(9) { fail() }
        policy.onReset()
        assertFalse(policy.failed)
        assertEquals(Status.OK, policy.status)
        assertEquals(0, policy.autoCap)
        assertTrue(Open(1) in fail())
    }

    // ---- long offline in the background (06.12: after 50 minutes without network Android refused to bring the
    // service back to the foreground and the app crashed; Media3 leaves the foreground 10 minutes after playback stops)

    private fun offlinePolls(n: Int, background: Boolean): List<RecoveryAction> {
        var last = emptyList<RecoveryAction>()
        repeat(n) { last = policy.onRetryTimer(playing = true, streamCount = 1, online = false, background = background) }
        return last
    }

    @Test fun `offline in the background for long the player stops waiting`() {
        fail(streams = 1, online = false)
        val last = offlinePolls(RecoveryPolicy.OFFLINE_POLLS_IN_BACKGROUND, background = true)
        assertTrue(RecoveryAction.GiveUp in last)
        assertFalse(last.any { it is Arm })
    }

    @Test fun `just under the limit the player still waits`() {
        fail(streams = 1, online = false)
        val last = offlinePolls(RecoveryPolicy.OFFLINE_POLLS_IN_BACKGROUND - 1, background = true)
        assertFalse(RecoveryAction.GiveUp in last)
        assertEquals(10_000L, retryDelay(last))
    }

    @Test fun `on screen the player keeps waiting`() {
        fail(streams = 1, online = false)
        assertFalse(RecoveryAction.GiveUp in offlinePolls(RecoveryPolicy.OFFLINE_POLLS_IN_BACKGROUND + 5, background = false))
    }

    @Test fun `a moment online starts the count again`() {
        fail(streams = 1, online = false)
        offlinePolls(RecoveryPolicy.OFFLINE_POLLS_IN_BACKGROUND - 1, background = true)
        policy.onRetryTimer(playing = true, streamCount = 1, online = true)
        fail(streams = 1, online = false)
        assertFalse(RecoveryAction.GiveUp in offlinePolls(RecoveryPolicy.OFFLINE_POLLS_IN_BACKGROUND - 1, background = true))
    }

    @Test fun `the player gives up before the system leaves the foreground`() =
        assertTrue(RecoveryPolicy.OFFLINE_POLLS_IN_BACKGROUND * RecoveryPolicy.OFFLINE_POLL_MS < 10 * 60_000L)

    // ---- the rest of the events

    @Test fun `a rebuilt player drops every timer and starts the stream order again`() {
        policy.onOpened()
        fail()
        assertEquals(Timer.values().map { Disarm(it) }, policy.onPlayerRebuilt())
        assertTrue(Open(1) in fail())
    }

    @Test fun `quality chosen again lets the automatic one start from the top`() {
        policy.onReady()
        var t = 0L
        repeat(4) { policy.onBuffering(playing = true, autoQuality = true, now = t); t += 1_000 }
        policy.onQualityChanged()
        assertEquals(0, policy.autoCap)
    }

    @Test fun `a stopped player needs no stall watchdog`() = assertEquals(listOf(Disarm(Timer.STALL)), policy.onIdle())

    @Test fun `a retry is not run when nothing should play or nothing is left to open`() {
        assertTrue(policy.onRetryTimer(playing = false, streamCount = 3, online = true).isEmpty())
        assertTrue(policy.onRetryTimer(playing = true, streamCount = null, online = true).isEmpty())
        assertTrue(policy.onRetryTimer(playing = true, streamCount = 0, online = true).isEmpty())
    }

    @Test fun `a stall watchdog that fires after the sound came back does nothing`() =
        assertTrue(policy.onStallTimeout(playing = true, buffering = false, online = true).isEmpty())

    @Test fun `network coming back while the sound plays changes nothing`() {
        policy.onReady()
        assertTrue(policy.onNetworkAvailable(playing = true, hasItem = true, buffering = false, streamCount = 3).isEmpty())
    }
}
