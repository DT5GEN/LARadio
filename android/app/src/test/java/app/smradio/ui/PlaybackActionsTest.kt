package app.smradio.ui

import app.smradio.playback.LastStation
import app.smradio.playback.RadioPlayer
import app.smradio.playback.RadioPlayer.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the play controls send to the player, checked against a fake player that records the commands. */
class PlaybackActionsTest {
    private class FakePlayer : RadioPlayer {
        val calls = mutableListOf<String>()
        override var currentId: String? = null
        override var itemCount = 0
        override var playWhenReady = false
        override var state = State.IDLE
        override var durationMs: Long? = null
        override fun setItems(ids: List<String>, index: Int, startMs: Long?) { calls += "set ${ids.joinToString(",")} @$index from ${startMs ?: "live"}"; itemCount = ids.size; currentId = ids[index] }
        override fun prepare() { calls += "prepare" }
        override fun play() { calls += "play" }
        override fun pause() { calls += "pause" }
        override fun seekTo(ms: Long) { calls += "seek $ms" }
        override fun seekToStart() { calls += "start" }
        override fun next() { calls += "next" }
        override fun previous() { calls += "previous" }
        override fun clear() { calls += "clear"; itemCount = 0; currentId = null }
        override fun goLive() { calls += "live" }
    }

    private val player = FakePlayer()
    private val actions = PlaybackActions(player)

    @Test fun `a station plays inside its list so prev and next stay in it`() {
        assertTrue(actions.playList(listOf("a", "b", "c"), "b"))
        assertEquals(listOf("set a,b,c @1 from live", "prepare", "play"), player.calls)
    }

    @Test fun `a station missing from the list is not sent`() {
        assertFalse(actions.playList(listOf("a"), "x"))
        assertTrue(player.calls.isEmpty())
    }

    @Test fun `pressing play while reconnecting cancels the reconnection`() {
        player.playWhenReady = true
        actions.toggleRadio(reconnecting = true, offline = false)
        assertEquals(listOf("pause"), player.calls)
    }

    @Test fun `play on an idle station prepares it first`() {
        player.currentId = "a"; player.itemCount = 1
        actions.toggleRadio(reconnecting = false, offline = false)
        assertEquals(listOf("prepare", "play"), player.calls)
    }

    @Test fun `play and pause toggle`() {
        player.state = State.READY; player.currentId = "a"; player.itemCount = 1
        actions.toggleRadio(false, false)
        player.playWhenReady = true
        actions.toggleRadio(false, false)
        assertEquals(listOf("play", "pause"), player.calls)
    }

    @Test fun `a finished recording list starts again from the beginning`() {
        player.state = State.ENDED; player.currentId = "rec:r1"; player.itemCount = 1
        actions.toggleRecording()
        assertEquals(listOf("start", "play"), player.calls)
    }

    @Test fun `seeking uses the share of the duration and ignores unknown durations`() {
        actions.seekFraction(0.5f)
        player.durationMs = 200_000
        actions.seekFraction(0.25f)
        actions.seekFraction(7f)
        assertEquals(listOf("seek 50000", "seek 200000"), player.calls)
    }

    @Test fun `recordings start at their beginning`() {
        actions.playList(listOf("rec:r1", "rec:r2"), "rec:r2", startMs = 0)
        assertEquals("set rec:r1,rec:r2 @1 from 0", player.calls.first())
    }

    @Test fun `the restored item is only put back into an empty player, paused`() {
        actions.putBack(LastStation.Restore(listOf("a", "b"), 1), startMs = null)
        assertEquals(listOf("set a,b @1 from live"), player.calls)
        actions.putBack(LastStation.Restore(listOf("c"), 0), startMs = null)
        assertEquals(1, player.calls.size)
    }

    @Test fun `leaving the recordings puts the last station back paused, or empties the player`() {
        actions.backToRadio(LastStation.Restore(listOf("krrl"), 0))
        assertEquals(listOf("pause", "set krrl @0 from live"), player.calls)
        player.calls.clear()
        actions.backToRadio(null)
        assertEquals(listOf("pause", "clear"), player.calls)
    }

    @Test fun `go live needs something loaded`() {
        assertFalse(actions.goLive())
        player.currentId = "a"
        assertTrue(actions.goLive())
        assertEquals(listOf("live"), player.calls)
    }
}
