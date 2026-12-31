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
        override var silenced = false
        override var state = State.IDLE
        override var durationMs: Long? = null
        override var positionMs = 0L
        override fun setItems(ids: List<String>, index: Int, startMs: Long?) { calls += "set ${ids.joinToString(",")} @$index from ${startMs ?: "live"}"; itemCount = ids.size; currentId = ids[index] }
        override fun prepare() { calls += "prepare" }
        override fun play() { calls += "play" }
        override fun pause() { calls += "pause" }
        override fun seekTo(ms: Long) { calls += "seek $ms"; positionMs = ms }
        override fun seekToStart() { calls += "start" }
        override fun next() { calls += "next" }
        override fun previous() { calls += "previous" }
        override fun clear() { calls += "clear"; itemCount = 0; currentId = null }
        override fun goLive() { calls += "live" }
        override fun stop() { calls += "stop"; state = State.IDLE }
        var shuffled = false
        override fun setShuffle(on: Boolean) { shuffled = on }
        override fun setVolume(v: Float) { calls += "volume $v" }
    }

    private val player = FakePlayer()
    private val actions = PlaybackActions(player)

    @Test fun `a station plays inside its list so prev and next stay in it`() {
        assertTrue(actions.playList(listOf("a", "b", "c"), "b"))
        assertEquals(listOf("set a,b,c @1 from live", "prepare", "play"), player.calls)
    }

    @Test fun `hushed for another sound of the app and on from the same place`() {
        player.currentId = "a"; player.playWhenReady = true; player.state = RadioPlayer.State.READY
        actions.hush(recording = false)
        player.playWhenReady = false
        actions.hush(recording = false)
        actions.unhush()
        actions.unhush()
        assertEquals(listOf("pause", "play"), player.calls)
    }

    @Test fun `a song being recorded is not broken off by a pause`() {
        player.currentId = "a"; player.playWhenReady = true
        actions.hush(recording = true)
        actions.unhush()
        assertEquals(listOf("volume 0.0", "volume 1.0"), player.calls)
    }

    @Test fun `what was silent stays silent, and so does what is chosen meanwhile`() {
        player.currentId = "a"
        actions.hush(recording = false)
        actions.unhush()
        assertTrue(player.calls.isEmpty())
        player.playWhenReady = true
        actions.hush(recording = false)
        player.playWhenReady = false; player.currentId = "b"
        actions.unhush()
        assertEquals(listOf("pause"), player.calls)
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

    @Test fun `silenced by another app for a while it shows play, and the first press plays`() {
        player.state = State.READY; player.currentId = "a"; player.itemCount = 1
        player.playWhenReady = true; player.silenced = true
        actions.toggleRadio(false, false)
        actions.toggleRecording()
        assertEquals(listOf("play", "play"), player.calls)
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

    // a paragraph of the lyrics played from a saved recording: from its start, paused at its end

    @Test fun `a paragraph loads the recording at its start and plays`() {
        actions.playClip("rec:1", startMs = 9_600, endMs = 15_300)
        assertEquals(listOf("set rec:1 @0 from 9600", "prepare", "play"), player.calls)
    }

    @Test fun `in the recording that is already loaded a paragraph only seeks`() {
        player.currentId = "rec:1"; player.itemCount = 1; player.state = State.READY
        actions.playClip("rec:1", startMs = 9_600, endMs = 15_300)
        assertEquals(listOf("seek 9600", "play"), player.calls)
    }

    @Test fun `the paragraph pauses at its end`() {
        actions.playClip("rec:1", startMs = 9_600, endMs = 15_300)
        player.playWhenReady = true
        player.positionMs = 12_000
        assertTrue(actions.clipTick())
        player.positionMs = 15_300
        assertFalse(actions.clipTick())
        assertEquals("pause", player.calls.last())
        assertFalse(actions.clipTick())
    }

    @Test fun `pause or another item ends the paragraph without touching the player`() {
        actions.playClip("rec:1", startMs = 0, endMs = 5_000)
        player.playWhenReady = false
        assertFalse(actions.clipTick())
        actions.playClip("rec:1", startMs = 0, endMs = 5_000)
        player.playWhenReady = true
        player.currentId = "kiis"
        val before = player.calls.size
        assertFalse(actions.clipTick())
        assertEquals(before, player.calls.size)
    }

    @Test fun `saved songs play shuffled when shuffle is on, a station never`() {
        actions.playList(listOf("rec:1", "rec:2", "rec:3"), "rec:2", startMs = 0L, shuffle = true)
        assertTrue(player.shuffled)
        actions.playList(listOf("a", "b"), "a")
        assertFalse(player.shuffled)
    }

    @Test fun `turning shuffle on while saved songs play shuffles the rest at once, not the radio`() {
        actions.shuffleRecordings(on = true, playingRecording = false)
        assertFalse(player.shuffled)
        actions.shuffleRecordings(on = true, playingRecording = true)
        assertTrue(player.shuffled)
    }

    // ---- the play button held long: the radio is switched off (user 06.12: a paused station keeps buffering)

    @Test fun `switching off pauses and stops so nothing loads any more`() {
        player.currentId = "a"; player.itemCount = 1; player.playWhenReady = true; player.state = State.READY
        assertTrue(actions.powerOff())
        assertEquals(listOf("pause", "stop"), player.calls)
    }

    @Test fun `with nothing loaded there is nothing to switch off`() {
        assertFalse(actions.powerOff())
        assertTrue(player.calls.isEmpty())
    }

    @Test fun `a stopped station shows as off`() {
        player.currentId = "a"; player.itemCount = 1; player.playWhenReady = false; player.state = State.IDLE
        assertTrue(actions.isOff())
        player.state = State.READY
        assertFalse(actions.isOff())
    }

    @Test fun `play on a switched off station loads it again`() {
        player.currentId = "a"; player.itemCount = 1; player.playWhenReady = true; player.state = State.READY
        actions.powerOff()
        player.playWhenReady = false
        player.calls.clear()
        actions.toggleRadio(reconnecting = false, offline = false)
        assertEquals(listOf("prepare", "play"), player.calls)
    }
}
