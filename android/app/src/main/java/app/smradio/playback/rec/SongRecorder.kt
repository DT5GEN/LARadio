package app.smradio.playback.rec

import kotlinx.coroutines.flow.StateFlow

/** What the player screen asks of the song recorder ([TrackRecorder]); a fake in the ViewModel tests. */
interface SongRecorder {
    val state: StateFlow<RecState>
    /** REC: start, wait for the next song, or stop and save */
    fun toggle(meta: RecMeta?)
    /** the song at the listening position and how far into it the listener is */
    fun songClock(): SongClock?
    /** cancel the wait for the next song */
    fun disarm()
    /** save the song finishing in the background up to this moment */
    fun stopBackground()
    /** what a switch to another station would do to the recording that runs now; null: nothing is recorded */
    fun switched(): RecPress.Switched? = null
}
