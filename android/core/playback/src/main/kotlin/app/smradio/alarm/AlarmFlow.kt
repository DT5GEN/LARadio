package app.smradio.alarm

/**
 * What sounds while the alarm rings. It is asked several times a second, told what is really heard, and answers how loud
 * each source must be ([Scene]); the service only does it. The rule over all others: it is never silent. The tune leaves
 * only for something that is heard, and comes back whenever that falls silent.
 *
 * The tune plays first and the radio connects meanwhile. After [TUNE_MS] a radio that sounds takes over. One that has not
 * sounded by [RADIO_WAIT_MS], or falls silent for [RADIO_SILENT_MS] later, is given up for this ring: the recordings
 * play in [order], and the tune when none of them can be played.
 *
 * In a call it is quiet: to the end of one that began while it rings, but no longer than [OLD_CALL_MS] in one from before
 * it, because the one who talked may have fallen asleep; then it grows from the beginning.
 */
class AlarmFlow(
    private val start: Long,
    radio: Boolean,
    /** the recordings already shuffled; empty: the tune takes their place */
    private val order: List<String> = emptyList(),
    private val gently: Boolean = true,
) {
    enum class Phase { WAITING, RADIO, RECORDINGS, TUNE }
    enum class Track { LOADING, SOUNDS, FAILED, ENDED }

    /** What is heard now; [track] is about the recording the last [Scene] asked for. */
    data class Heard(val radio: Boolean = false, val track: Track = Track.LOADING, val inCall: Boolean = false)

    /** The loudness of each source from 0 to 1; null: it must not be there at all. */
    data class Scene(val phase: Phase, val tune: Float?, val radio: Float?, val recording: String?, val recordingLoud: Float = 0f, /** grows with every recording to be opened, also when it is the same one again */ val turn: Int = 0, /** held down for a call */ val quiet: Boolean = false)

    var phase = if (radio) Phase.WAITING else Phase.TUNE
        private set
    private val afterTune = !radio && order.isNotEmpty()
    private var last = start
    private var tune = 1f
    private var radioLoud = 0f
    private var trackLoud = 0f
    private var radioHeard = start
    private var at = 0
    private var turn = 0
    private var trackSince = start
    private var trackHeard = start
    private var failures = 0
    /** the call from before the ring is still going on; null: not asked yet */
    private var oldCall: Boolean? = null
    private var growsFrom = start

    fun tick(now: Long, heard: Heard): Scene {
        val dt = (now - last).coerceIn(0, 1_000)
        last = now
        when (phase) {
            Phase.WAITING -> {
                if (heard.radio) radioHeard = now
                if (heard.radio && now - start >= TUNE_MS) phase = Phase.RADIO
                else if (now - start >= RADIO_WAIT_MS) leaveRadio(now)
            }
            Phase.RADIO -> if (heard.radio) radioHeard = now else if (now - radioHeard >= RADIO_SILENT_MS) leaveRadio(now)
            Phase.RECORDINGS -> tracks(now, heard.track)
            Phase.TUNE -> if (afterTune && failures == 0 && now - start >= TUNE_MS) toRecordings(now)
        }
        val radioOn = phase == Phase.RADIO && now - radioHeard < PAUSE_MS
        val trackOn = phase == Phase.RECORDINGS && failures == 0 && now - trackHeard < PAUSE_MS && heardOnce
        tune = to(tune, !radioOn && !trackOn, dt)
        radioLoud = to(radioLoud, phase == Phase.RADIO, dt)
        trackLoud = to(trackLoud, phase == Phase.RECORDINGS && heardOnce, dt)
        val quiet = quiet(now, heard.inCall)
        val all = loud(now) * if (quiet) IN_CALL else 1f
        return Scene(
            phase,
            tune = if (tune > 0f) tune * all else null,
            radio = if (phase == Phase.WAITING || phase == Phase.RADIO) radioLoud * all else null,
            recording = if (phase == Phase.RECORDINGS) order[at] else null,
            recordingLoud = trackLoud * all,
            turn = turn,
            quiet = quiet,
        )
    }

    private fun quiet(now: Long, inCall: Boolean): Boolean {
        val old = oldCall ?: inCall.also { oldCall = it }
        if (!old) return inCall
        if (inCall && now - start < OLD_CALL_MS) return true
        if (growsFrom == start) growsFrom = now
        if (!inCall) oldCall = false
        return false
    }

    /** a recording has sounded since the recordings began: until then the tune is not to leave */
    private var heardOnce = false

    private fun tracks(now: Long, track: Track) {
        when (track) {
            Track.SOUNDS -> { trackHeard = now; heardOnce = true; failures = 0 }
            Track.ENDED -> step(now)
            Track.FAILED -> failed(now)
            Track.LOADING -> if (now - maxOf(trackSince, trackHeard) >= TRACK_WAIT_MS) failed(now)
        }
    }

    private fun failed(now: Long) {
        if (++failures >= order.size) phase = Phase.TUNE else step(now)
    }

    private fun step(now: Long) {
        at = (at + 1) % order.size
        turn++
        trackSince = now
    }

    private fun leaveRadio(now: Long) { if (order.isEmpty()) phase = Phase.TUNE else toRecordings(now) }

    private fun toRecordings(now: Long) { phase = Phase.RECORDINGS; trackSince = now; trackHeard = now }

    /** From a tenth to the full loudness in half a minute. */
    private fun loud(now: Long): Float = if (!gently) 1f else (0.1f + 0.9f * (now - growsFrom) / GROW_MS).coerceIn(0.1f, 1f)

    private fun to(from: Float, up: Boolean, dt: Long): Float = (from + (if (up) dt else -dt) / FADE_MS).coerceIn(0f, 1f)

    companion object {
        const val TUNE_MS = 15_000L
        const val RADIO_WAIT_MS = 45_000L
        const val RADIO_SILENT_MS = 20_000L
        /** a hitch; when it is longer the tune is back while the source is waited for */
        const val PAUSE_MS = 1_000L
        const val TRACK_WAIT_MS = 8_000L
        const val GROW_MS = 30_000L
        const val FADE_MS = 2_000f
        const val IN_CALL = 0.05f
        const val OLD_CALL_MS = 60_000L
    }
}
