package app.smradio.playback.rec

/** What a press on REC should do. Pure decision; [TrackRecorder] carries it out. */
object RecPress {
    /** The ICY title mark the listener is hearing right now. */
    data class Mark(val music: Boolean, val fromStart: Boolean)

    data class Input(
        /** the stream is MP3/AAC/OGG (an HLS station: its segments are understood, D-149) */
        val formatSupported: Boolean,
        /** some audio is already in the rolling buffer */
        val hasAudio: Boolean,
        /** "record the air" mode */
        val continuous: Boolean,
        /** "whole songs only" mode */
        val wholeOnly: Boolean,
        /** the station sends titles (ICY or ID3) and at least one arrived */
        val titles: Boolean,
        /** the title mark at the listening position, null before the first mark */
        val current: Mark?,
        /** the user insists: second press while waiting, or again while the refusal is on the display */
        val confirmed: Boolean,
        /** the next song, already downloaded but not heard yet; else the next mark of any kind */
        val upcoming: Mark? = null,
        /** the sound comes from the buffer after a pause, not from the air */
        val behind: Boolean = false,
    )

    enum class Decision {
        UNSUPPORTED,
        NOT_READY,
        /** wait for the next song and record it whole */
        ARM,
        /** looks like a jingle or an ad: tell the user, a second press within [CONFIRM_MS] records anyway */
        CONFIRM_JINGLE,
        /** record from the listening position until STOP, whatever the metadata says */
        FORCE,
        /** record the current song (from its start when it is in the buffer) */
        RECORD,
        /** on the air: the next song has come in these seconds, it is the one waited for: record it from its first byte */
        RECORD_UPCOMING,
        /** from the buffer: the song that is heard has no beginning here. Nothing is recorded, a second press takes what there is of it */
        NOT_WHOLE,
        /** from the buffer: a jingle or an ad is heard, the next song is not heard yet. Nothing is recorded */
        NOT_A_SONG,
    }

    const val CONFIRM_MS = 10_000L

    /** How long an answer of [letters] stays: to its end at the pace of the running line, a second press counts as long. */
    fun saidMs(letters: Int): Long = (5_000L + letters * 200L).coerceAtLeast(CONFIRM_MS)

    /** How a running recording ends. */
    enum class Kind {
        /** the song from its title mark: ends at the next mark of any kind */
        SONG,
        /** started by the user against the metadata or without titles: ends when the next song starts */
        UNTIL_NEXT_SONG,
        /** "record the air": only STOP or the time limit */
        AIR,
    }

    /** Does the title [mark] that just arrived end a recording of this [kind]? */
    fun stopsAt(kind: Kind, mark: Mark): Boolean = when (kind) {
        Kind.SONG -> true
        Kind.UNTIL_NEXT_SONG -> mark.music && mark.fromStart
        Kind.AIR -> false
    }

    fun maxMs(kind: Kind): Long = if (kind == Kind.AIR) 3 * 60 * 60_000L else 20 * 60_000L

    /**
     * A song recording that is clearly longer than the song ([expectedMs], from the lyrics database) while no next
     * title came: the station stopped sending titles (04.12 02:10, three songs in one file), so it ends here (D-136).
     * Only for [Kind.SONG] — it started at the song's own beginning, so the file length is the song position.
     */
    fun overrun(kind: Kind, audioMs: Long, expectedMs: Long?): Boolean =
        kind == Kind.SONG && expectedMs != null && audioMs > expectedMs + OVERRUN_GRACE_MS

    const val OVERRUN_GRACE_MS = 30_000L

    const val AIR_AFTER_SWITCH_MS = 5 * 60_000L

    /**
     * The listener switched away while recording: how much longer the recording may run on its own connection,
     * or null to save it now (another one is already finishing in the background, or the limit is reached).
     */
    fun afterSwitch(kind: Kind, backgroundBusy: Boolean, elapsedMs: Long): Long? {
        if (backgroundBusy) return null
        val left = maxMs(kind) - elapsedMs
        if (left <= 0) return null
        return if (kind == Kind.AIR) minOf(left, AIR_AFTER_SWITCH_MS) else left
    }

    /** What becomes of the recording when the listener switches to another station. */
    enum class Switched { SAVED_NOW, AIR_GOES_ON, SONG_GOES_ON }

    /** [ownConnection]: the stream can be read a second time (not HLS). */
    fun switched(kind: Kind, backgroundBusy: Boolean, elapsedMs: Long, ownConnection: Boolean): Switched = when {
        !ownConnection || afterSwitch(kind, backgroundBusy, elapsedMs) == null -> Switched.SAVED_NOW
        kind == Kind.AIR -> Switched.AIR_GOES_ON
        else -> Switched.SONG_GOES_ON
    }

    /** Does a title on the background connection end the recording? Its [first] title is the song still playing. */
    fun backgroundStops(kind: Kind, music: Boolean, first: Boolean, sameTitle: Boolean): Boolean {
        if (first && sameTitle) return false
        return stopsAt(kind, Mark(music, fromStart = true))
    }

    /**
     * The listener came back to the station whose song is finishing in the background: REC stops and saves that
     * recording instead of starting a second one of the same air. A recording running here is stopped first.
     */
    fun stopsBackground(currentStation: String?, backgroundStation: String?, recordingHere: Boolean): Boolean =
        !recordingHere && currentStation != null && currentStation == backgroundStation

    /**
     * The station sends no names of songs, so the start of the next one would never come (D-226): nothing arrived, or
     * the [only] title since the connection has been standing for [heldMs], longer than a song or an ad break lasts.
     * [marks]: title marks in the buffer; one that came later than the connection proves that titles change.
     */
    fun noSongTitles(marks: Int, only: Mark?, heldMs: Long): Boolean =
        marks == 0 || marks == 1 && only != null && !only.fromStart && heldMs >= if (only.music) SAME_SONG_MS else SAME_NAME_MS

    private const val SAME_SONG_MS = 8 * 60_000L
    private const val SAME_NAME_MS = 3 * 60_000L

    fun decide(i: Input): Decision {
        if (!i.formatSupported) return Decision.UNSUPPORTED
        if (!i.hasAudio) return Decision.NOT_READY
        if (i.continuous) return Decision.RECORD
        val jingle = i.current?.music == false
        if (jingle && i.confirmed) return Decision.FORCE
        val songAhead = i.upcoming != null && i.upcoming.music && i.upcoming.fromStart
        val wholeNow = i.current != null && i.current.music && i.current.fromStart
        fun upcoming() = if (!i.behind) Decision.RECORD_UPCOMING else if (jingle) Decision.NOT_A_SONG else Decision.NOT_WHOLE
        if (i.wholeOnly && i.titles && !wholeNow && !i.confirmed) return if (songAhead) upcoming() else Decision.ARM
        if (jingle) return if (songAhead) upcoming() else Decision.CONFIRM_JINGLE
        return Decision.RECORD
    }
}
