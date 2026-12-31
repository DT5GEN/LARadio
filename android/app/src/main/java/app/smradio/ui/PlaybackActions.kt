package app.smradio.ui

import app.smradio.playback.LastStation
import app.smradio.playback.RadioPlayer

/** The play controls of the app as commands to a [RadioPlayer]; plain Kotlin, unit-tested with a fake player. */
class PlaybackActions(private val player: RadioPlayer) {

    /**
     * Plays [targetId] inside [ids] (so ⏮ ⏭ stay in the list). False when it is not in the list.
     * [shuffle]: saved songs in a random order after this one; a station list is always in order.
     */
    fun playList(ids: List<String>, targetId: String, startMs: Long? = null, shuffle: Boolean = false): Boolean {
        val index = ids.indexOf(targetId)
        if (index < 0) return false
        player.setShuffle(shuffle)
        player.setItems(ids, index, startMs)
        player.prepare()
        player.play()
        return true
    }

    /** What the button shows as "playing". A radio silenced by a recording with the mic shows ▶, and the press must play it. */
    private fun sounds() = player.playWhenReady && !player.silenced

    /** ▶/⏸ for the radio; while it reconnects or waits for the network, the press cancels that. */
    fun toggleRadio(reconnecting: Boolean, offline: Boolean) = when {
        reconnecting || offline -> player.pause()
        player.state == RadioPlayer.State.IDLE && player.currentId != null -> { player.prepare(); player.play() }
        sounds() -> player.pause()
        else -> player.play()
    }

    /** ▶/⏸ for a saved recording; a finished list starts again from the beginning. */
    fun toggleRecording() = when {
        player.state == RadioPlayer.State.IDLE && player.currentId != null -> { player.prepare(); player.play() }
        player.state == RadioPlayer.State.ENDED -> { player.seekToStart(); player.play() }
        sounds() -> player.pause()
        else -> player.play()
    }

    fun seekFraction(f: Float) {
        val d = player.durationMs ?: return
        if (d > 0) player.seekTo((d * f.coerceIn(0f, 1f)).toLong())
    }

    /** The shuffle switch on the recordings screen: while saved songs play it applies at once. */
    fun shuffleRecordings(on: Boolean, playingRecording: Boolean) {
        if (playingRecording) player.setShuffle(on)
    }

    fun next() = player.next()
    fun previous() = player.previous()

    /**
     * The play button held long (D-153): the radio is switched off — paused and stopped, so nothing loads or fills
     * the buffer in the background. Play loads it again. False when nothing is loaded.
     */
    fun powerOff(): Boolean {
        if (player.currentId == null) return false
        player.pause()
        player.stop()
        return true
    }

    /** Switched off: a station is set but nothing plays or loads. */
    fun isOff(): Boolean = player.currentId != null && !player.playWhenReady && player.state == RadioPlayer.State.IDLE

    /** False when nothing is loaded. */
    fun goLive(): Boolean {
        if (player.currentId == null) return false
        player.goLive()
        return true
    }

    /** After process death: the last item back into an empty player, paused and not prepared. */
    fun putBack(plan: LastStation.Restore, startMs: Long?) {
        if (player.itemCount > 0) return
        player.setItems(plan.ids, plan.index, startMs)
    }

    /** the paragraph being played from a recording: its item and where it stops */
    private var clip: Pair<String, Long>? = null

    /** A paragraph of the lyrics from a saved recording: from [startMs], paused at [endMs] by [clipTick]. */
    fun playClip(id: String, startMs: Long, endMs: Long) {
        if (player.currentId == id && player.state != RadioPlayer.State.IDLE) {
            player.seekTo(startMs)
        } else {
            player.setItems(listOf(id), 0, startMs)
            player.prepare()
        }
        player.play()
        clip = id to endMs
    }

    /** Called often while a paragraph plays; false when it is over (paused at its end, or the listener paused or switched). */
    fun clipTick(): Boolean {
        val (id, end) = clip ?: return false
        if (player.currentId != id || !player.playWhenReady) {
            clip = null
            return false
        }
        if (player.positionMs >= end) {
            player.pause()
            clip = null
            return false
        }
        return true
    }

    /** what was paused for another sound of the app, and is it only muted */
    private var hushed: String? = null
    private var muted = false

    /**
     * Silence for a while: a piece of a song is listened to, or a video is filmed. [recording]: a song is being
     * recorded from the air, a pause would break it off, so the radio only loses its voice.
     */
    fun hush(recording: Boolean) {
        if (hushed != null || muted || !sounds()) return
        if (recording) { muted = true; player.setVolume(0f) } else { hushed = player.currentId; player.pause() }
    }

    /** ...and on from the same place, unless the listener has chosen something else meanwhile. */
    fun unhush() {
        if (muted) player.setVolume(1f)
        val id = hushed
        muted = false
        hushed = null
        if (id == null || id != player.currentId || player.playWhenReady) return
        if (player.state == RadioPlayer.State.IDLE) player.prepare()
        player.play()
    }

    /** "✕ РАДИО": leave the recordings; the last station comes back paused, or the player is emptied. */
    fun backToRadio(plan: LastStation.Restore?) {
        player.pause()
        if (plan == null) player.clear() else player.setItems(plan.ids, plan.index, null)
    }
}
