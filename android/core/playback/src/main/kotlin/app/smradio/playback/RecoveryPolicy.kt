package app.smradio.playback

/** What [RecoveryPolicy] asks the player to do. The service executes the actions in order. */
sealed interface RecoveryAction {
    /** Open stream number [index] of the station's stream list in preference order (0 = preferred). */
    data class Open(val index: Int) : RecoveryAction

    /** Open the stream that is loaded now once more (or the preferred one if it is gone). */
    data object Reopen : RecoveryAction

    /** Stop loading; the playlist and the play request stay. */
    data object Stop : RecoveryAction

    /** (Re)start [timer]; a timer that is already running is replaced. */
    data class Arm(val timer: RecoveryPolicy.Timer, val delayMs: Long) : RecoveryAction

    data class Disarm(val timer: RecoveryPolicy.Timer) : RecoveryAction

    /** Automatic quality stepped down ([RecoveryPolicy.autoCap] grew): pick a lighter stream. */
    data object LowerQuality : RecoveryAction

    /**
     * No network for long while the app is in the background: pause. Media3 leaves the foreground 10 minutes after
     * playback stops, and Android refuses to bring a service back to the foreground from the background (06.12 crash).
     */
    data object GiveUp : RecoveryAction
}

/**
 * Decides how a live stream recovers (docs/CONCEPT.md 5.3, 5.4). Pure Kotlin, no Android, no clock of its own:
 * [PlaybackService] reports player events with the facts it knows and executes the returned [RecoveryAction]s.
 *
 *  - a failed stream falls back to the next stream of the same station;
 *  - when every stream failed, the round ends: wait for the network or retry with growing pauses;
 *  - a station that never played is marked unavailable after [MAX_ROUNDS_NEVER_PLAYED] rounds, one that already played
 *    is retried forever (tunnels, dead zones);
 *  - a stream stuck in buffering is reopened ([Timer.STALL]); two stalls within [STALL_WINDOW_MS] step AUTO quality down;
 *  - offline in the background for [OFFLINE_POLLS_IN_BACKGROUND] polls in a row, the player pauses ([RecoveryAction.GiveUp]).
 */
class RecoveryPolicy(
    var startTimeoutMs: Long,
    var stallRestartMs: Long,
) {
    enum class Status { OK, RECONNECTING, OFFLINE }

    enum class Timer { START, STALL, RETRY }

    var status = Status.OK
        private set

    /** All streams failed for a station that never played in this session. */
    var failed = false
        private set

    /** How many steps AUTO quality went down for the current station (0..2). */
    var autoCap = 0
        private set

    private var attempt = 0
    private var round = 0
    private var ready = false
    private var playedOnce = false
    private var retryPending = false
    /** the stream is lost and the next try is counted down */
    val retrying: Boolean get() = retryPending
    /** offline polls in a row; on screen they do not count towards [OFFLINE_POLLS_IN_BACKGROUND] */
    private var offlinePolls = 0
    private val stalls = ArrayDeque<Long>()

    /** Another station was chosen. */
    fun onReset(): List<RecoveryAction> {
        attempt = 0
        round = 0
        autoCap = 0
        ready = false
        playedOnce = false
        retryPending = false
        offlinePolls = 0
        stalls.clear()
        status = Status.OK
        failed = false
        return listOf(RecoveryAction.Disarm(Timer.RETRY), RecoveryAction.Disarm(Timer.STALL))
    }

    /** The player was rebuilt (buffer profile changed) with the same playlist. */
    fun onPlayerRebuilt(): List<RecoveryAction> {
        attempt = 0
        round = 0
        ready = false
        retryPending = false
        return Timer.values().map { RecoveryAction.Disarm(it) }
    }

    fun onQualityChanged() {
        autoCap = 0
    }

    /** A stream was (re)opened or a new playlist item became current. */
    fun onOpened(): List<RecoveryAction> {
        ready = false
        return listOf(
            RecoveryAction.Disarm(Timer.START),
            RecoveryAction.Disarm(Timer.STALL),
            RecoveryAction.Arm(Timer.START, startTimeoutMs),
        )
    }

    fun onReady(): List<RecoveryAction> {
        ready = true
        playedOnce = true
        round = 0
        offlinePolls = 0
        status = Status.OK
        failed = false
        return listOf(RecoveryAction.Disarm(Timer.START), RecoveryAction.Disarm(Timer.STALL))
    }

    /** The player went to BUFFERING; [now] is any monotonic time in ms. */
    fun onBuffering(playing: Boolean, autoQuality: Boolean, now: Long): List<RecoveryAction> {
        if (!ready || !playing) return emptyList()
        val out = ArrayList<RecoveryAction>()
        if (recordStall(autoQuality, now)) out += RecoveryAction.LowerQuality
        out += RecoveryAction.Arm(Timer.STALL, stallRestartMs)
        return out
    }

    /** The player went to IDLE or ENDED. */
    fun onIdle(): List<RecoveryAction> = listOf(RecoveryAction.Disarm(Timer.STALL))

    /** The user paused (or the sleep timer did): all recovery work stops. */
    fun onPaused(): List<RecoveryAction> {
        retryPending = false
        offlinePolls = 0
        status = Status.OK
        return Timer.values().map { RecoveryAction.Disarm(it) }
    }

    /**
     * The current stream failed (player error). [streamCount] = streams of the current station, null when the
     * station is not in the catalog any more.
     */
    fun onStreamFailed(playing: Boolean, streamCount: Int?, online: Boolean): List<RecoveryAction> {
        val out = mutableListOf<RecoveryAction>(RecoveryAction.Disarm(Timer.START), RecoveryAction.Disarm(Timer.STALL))
        if (!playing || streamCount == null) return out
        attempt++
        if (attempt < streamCount) {
            out += RecoveryAction.Open(attempt)
            return out
        }
        attempt = 0
        out += RecoveryAction.Stop
        if (!online) {
            status = Status.OFFLINE
            out += retry(OFFLINE_POLL_MS)
            return out
        }
        round++
        if (!playedOnce && round >= MAX_ROUNDS_NEVER_PLAYED) {
            round = 0
            status = Status.OK
            failed = true
            return out
        }
        status = Status.RECONNECTING
        out += retry(BACKOFF_MS[(round - 1).coerceIn(0, BACKOFF_MS.lastIndex)])
        return out
    }

    fun onStartTimeout(playing: Boolean, ready: Boolean, streamCount: Int?, online: Boolean): List<RecoveryAction> =
        if (playing && !ready) onStreamFailed(playing, streamCount, online) else emptyList()

    /** [background]: the app is not on screen (only then does a long wait end in [RecoveryAction.GiveUp]). */
    fun onRetryTimer(playing: Boolean, streamCount: Int?, online: Boolean, background: Boolean = false): List<RecoveryAction> {
        retryPending = false
        if (!playing || streamCount == null) return emptyList()
        if (!online) {
            offlinePolls++
            if (background && offlinePolls >= OFFLINE_POLLS_IN_BACKGROUND) {
                offlinePolls = 0
                return listOf(RecoveryAction.GiveUp)
            }
            return listOf(retry(OFFLINE_POLL_MS))
        }
        offlinePolls = 0
        return if (streamCount > 0) listOf(RecoveryAction.Open(0)) else emptyList()
    }

    fun onStallTimeout(playing: Boolean, buffering: Boolean, online: Boolean): List<RecoveryAction> =
        if (playing && buffering) reconnect(online) else emptyList()

    fun onNetworkAvailable(
        playing: Boolean,
        hasItem: Boolean,
        buffering: Boolean,
        streamCount: Int?,
        online: Boolean = true,
    ): List<RecoveryAction> {
        if (!playing || !hasItem) return emptyList()
        return when {
            retryPending -> listOf(RecoveryAction.Disarm(Timer.RETRY)) + onRetryTimer(playing, streamCount, online)
            ready && buffering -> reconnect(online)
            else -> emptyList()
        }
    }

    /** The listener asked for the live broadcast: drop the buffer, start the fallback order from the top. */
    fun onGoLive(online: Boolean): List<RecoveryAction> {
        retryPending = false
        attempt = 0
        return listOf(RecoveryAction.Disarm(Timer.RETRY)) + reconnect(online)
    }

    private fun reconnect(online: Boolean): List<RecoveryAction> {
        if (!online) {
            status = Status.OFFLINE
            return listOf(RecoveryAction.Stop, retry(OFFLINE_POLL_MS))
        }
        status = Status.RECONNECTING
        return listOf(RecoveryAction.Reopen)
    }

    private fun retry(delayMs: Long): RecoveryAction {
        retryPending = true
        return RecoveryAction.Arm(Timer.RETRY, delayMs)
    }

    /** True when this stall makes AUTO quality step down. */
    private fun recordStall(autoQuality: Boolean, now: Long): Boolean {
        stalls.addLast(now)
        while (stalls.isNotEmpty() && now - stalls.first() > STALL_WINDOW_MS) stalls.removeFirst()
        if (!autoQuality || stalls.size < 2 || autoCap >= 2) return false
        stalls.clear()
        autoCap++
        return true
    }

    companion object {
        const val MAX_ROUNDS_NEVER_PLAYED = 3
        val BACKOFF_MS = longArrayOf(2_000L, 4_000L, 8_000L, 15_000L)
        const val OFFLINE_POLL_MS = 10_000L
        /** 45 polls of 10 s = 7.5 minutes, under the 10 minutes Media3 keeps the foreground after playback stops */
        const val OFFLINE_POLLS_IN_BACKGROUND = 45
        const val STALL_WINDOW_MS = 120_000L
    }
}
