package app.smradio.playback

import kotlinx.coroutines.flow.MutableStateFlow

/** Live numbers for the UI, written by PlaybackService (same process), read by the player screen. */
object LiveStats {
    /** Seconds of audio buffered ahead of the playback position. */
    val bufferedSec = MutableStateFlow(0)

    /** Seconds the listener is behind the live broadcast (see [LiveDelay]); 0 = on air. */
    val behindSec = MutableStateFlow(0)

    /** While paused: seconds of the broadcast the full buffer could not keep (see [LiveDelay.missedMs]). */
    val missedSec = MutableStateFlow(0)

    /** The moment of the broadcast that is heard now. */
    val air = AirClock()
}
