package app.smradio.playback

/** The moment of the broadcast that is heard: [atMs] of the monotonic clock, on [station]. */
data class AirMoment(val station: String?, val atMs: Long)

/**
 * Which moment of the broadcast the listener hears: the present less the silence since the stream was opened. On pause
 * and while the player waits for data it stands, afterwards it goes on from the same place; a stream opened again (the
 * jump to the live broadcast, a reconnect) moves it on by what was skipped. The place in a song that is known only from
 * a tapped line is counted by it, not by the clock of the phone.
 *
 * Unlike [LiveDelay.behindMs] it is not cut to what the buffer holds: the sound goes on from where it stopped until the
 * stream is opened again. Written by PlaybackService, on the main thread; times are monotonic milliseconds.
 */
class AirClock {
    private val silence = LiveDelay()
    private var station: String? = null

    fun onStation(id: String?) { station = id }

    fun onSound(on: Boolean, now: Long) = if (on) silence.onResume(now) else silence.onPause(now)

    fun onOpened(now: Long, sounding: Boolean) = silence.onLive(now, sounding)

    fun heard(now: Long) = AirMoment(station, now - silence.pausedMs(now))
}
