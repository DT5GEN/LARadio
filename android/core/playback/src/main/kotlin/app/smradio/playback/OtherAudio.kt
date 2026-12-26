package app.smradio.playback

/**
 * What the radio does when another app plays sound without asking for audio focus (a YouTube or Telegram video
 * often does not ask; then Android tells the radio nothing and both play at full volume — "too selfish", D-122).
 * The service watches the system's list of active players and calls [onChange]; this class remembers whether it
 * ducked or paused the radio, so it undoes only its own action. Apps that do ask for the focus for good pause the
 * player through Android: after a voice message or a video the radio comes back at once ([onFocusLost]). YouTube calls
 * its sound music, as a player or another radio does; after music the radio comes back too, but only when it has been
 * silent for [MUSIC_SILENCE_MS]: a player changing its song keeps the sound, two players do not fight (D-174, D-196).
 * Plain Kotlin, ms.
 */
class OtherAudio {
    enum class Mode(val volume: Float) {
        /** quieter (20 %) while the other app plays */
        DUCK(0.2f),
        /** much quieter (10 %): for loud videos */
        DUCK_QUIET(0.1f),
        /** pause, and play again if the other app stops within [RESUME_WITHIN_MS] */
        PAUSE(0f),
        OFF(1f);

        companion object {
            /** with no saved choice the radio pauses: that is what the listener expects; quieter is a choice (D-180) */
            fun of(name: String?): Mode = entries.firstOrNull { it.name == name } ?: PAUSE
        }
    }

    enum class Action { DUCK, RESTORE, PAUSE, RESUME, NONE }

    /** why the radio will not come back by itself; for the log */
    enum class Refusal { TOO_LATE, PRESS_ONLY, TAKEN_AGAIN, NOT_HEARD, LEFT_ALONE }

    private var ducked = false
    private var pausedAt: Long? = null
    /** the pause came with a lost focus; the sound that took it has been heard since */
    private var byFocus = false
    private var heard = false
    /** how many foreign sounds were there when the listener pressed play: he agreed to them, only new ones count */
    private var accepted = 0
    /** the last foreign sound was music; since when it is silent */
    private var byMusic = false
    private var quietSince: Long? = null
    private var refusal: Refusal? = null
    private var resumedAt: Long? = null
    private var bounces = 0

    /** a lost focus waits for the end of the sound that took it (a voice at the ear counts as a sound then) */
    val waiting: Boolean get() = byFocus && pausedAt != null

    /** the radio waits for anything at all: the end of a sound, with or without a lost focus, or of a recording with the mic */
    val expecting: Boolean get() = pausedAt != null || micPausedAt != null

    /** call [onChange] again at this moment, if nothing changes before: the silence after music is counted */
    val checkAt: Long? get() = quietSince?.takeIf { pausedAt != null }?.plus(MUSIC_SILENCE_MS)

    /** The reason, once. */
    fun takeRefusal(): Refusal? = refusal.also { refusal = null }

    /** The radio waits for nothing any more, [why] it gave up. */
    private fun forget(why: Refusal? = null) {
        pausedAt = null
        byFocus = false
        quietSince = null
        if (why != null) refusal = why
    }

    /**
     * Another app took the audio focus for good and the player paused itself. Telegram does it for a voice message,
     * a music player or another radio for its music; Android does not tell them apart, the kind of the sound does
     * ([onChange]). [wasPlaying] false: the listener had paused the radio himself, that pause is his.
     */
    fun onFocusLost(mode: Mode, wasPlaying: Boolean, now: Long) {
        if (mode == Mode.OFF || !wasPlaying) return
        bounces = if (resumedAt?.let { now - it <= BOUNCE_MS } == true) bounces + 1 else 0
        accepted = 0
        byFocus = true
        heard = false
        byMusic = false
        quietSince = null
        pausedAt = now
        // taken back right after every resume: the other app wants the sound for itself
        if (bounces >= MAX_BOUNCES) forget(Refusal.TAKEN_AGAIN)
    }

    /** A foreign sound that is not music has just begun: noted at once, a short message ends before it settles. */
    fun onForeignVoice(now: Long) {
        if (!waiting) return
        if (now - (pausedAt ?: now) <= HEARD_WITHIN_MS) heard = true
        quietSince = null
    }

    /**
     * The listener pressed play: from now on the radio is his choice. Nothing waits to resume it, and the [others]
     * sounds that are there already are no reason to pause or to play quieter, nor is the [recording] that goes on.
     *
     * Meant so, a function and not an oversight: during a voice message the listener opens the shade, presses play and lets
     * the other person hear the song. It plays to the end of that recording and after it; the next one pauses it again.
     */
    fun onUserPlay(others: Int, recording: Boolean = this.recording) {
        forget()
        bounces = 0
        resumedAt = null
        accepted = others
        micPausedAt = null
        if (recording) micOverridden = true
    }

    /** The listener pressed pause while the radio waited: now the pause is his own. */
    fun onUserPause() {
        forget()
        micPausedAt = null
    }

    private var micPausedAt: Long? = null
    private var micOverridden = false
    /** another app records now */
    private var recording = false

    /**
     * Another app records with the microphone (a Telegram voice message; Telegram does not ask for audio focus, so
     * Android tells the radio nothing). Quieter is not enough — the music would get into the message — so the radio
     * pauses in every mode but [Mode.OFF] and plays again when the recording ends within [RESUME_WITHIN_MS]
     * (D-128). A radio the listener had paused stays paused; one he starts during the recording is left alone.
     * [playing]: it sounds or is about to ([wantsToPlay]) - a recording may begin while the radio reconnects (D-214).
     */
    fun onRecording(mode: Mode, recording: Boolean, playing: Boolean, now: Long): Action {
        this.recording = recording
        if (!recording) {
            micOverridden = false
            val at = micPausedAt ?: return Action.NONE
            micPausedAt = null
            if (playing) return Action.NONE
            refusal = when {
                mode == Mode.OFF -> Refusal.LEFT_ALONE
                now - at > RESUME_WITHIN_MS -> Refusal.TOO_LATE
                else -> return Action.RESUME
            }
            return Action.NONE
        }
        if (mode == Mode.OFF) return Action.NONE
        return when {
            micPausedAt != null && playing -> { micPausedAt = null; micOverridden = true; Action.NONE }
            playing && !micOverridden && micPausedAt == null -> { micPausedAt = now; Action.PAUSE }
            else -> Action.NONE
        }
    }

    /**
     * The players of other apps have changed: [others] of them sound now, [music] — one of them plays music (a
     * player, another radio), not a video or a voice. [afterMusic]: come back after music too (the listener's choice). [Action.RESUME] also means
     * full volume. When [checkAt] is set, call again then.
     */
    fun onChange(mode: Mode, others: Int, playing: Boolean, now: Long, music: Boolean = false, afterMusic: Boolean = true): Action {
        // his song for the other person: whatever the recording app sounds with it, the radio plays on
        accepted = if (recording && micOverridden) others else minOf(accepted, others)
        if (others <= accepted) return quiet(mode, playing, now, afterMusic)
        quietSince = null
        byMusic = music
        val ducking = mode == Mode.DUCK || mode == Mode.DUCK_QUIET
        if (waiting) {
            onForeignVoice(now)
            if (music && !afterMusic) forget(Refusal.PRESS_ONLY) else if (!heard) forget(Refusal.NOT_HEARD)
        }
        if (!ducking && ducked) { ducked = false; return Action.RESTORE }
        return when (mode) {
            Mode.OFF -> Action.NONE
            Mode.DUCK, Mode.DUCK_QUIET -> if (playing && !ducked) { ducked = true; Action.DUCK } else Action.NONE
            Mode.PAUSE -> when {
                // started again by hand during the sound
                pausedAt != null && playing -> { pausedAt = null; accepted = others; Action.NONE }
                playing && pausedAt == null -> { pausedAt = now; byFocus = false; Action.PAUSE }
                else -> Action.NONE
            }
        }
    }

    /** No foreign sound, or only those the listener agreed to. */
    private fun quiet(mode: Mode, playing: Boolean, now: Long, afterMusic: Boolean): Action {
        val restore = if (ducked) Action.RESTORE else Action.NONE
        ducked = false
        val at = pausedAt ?: return restore
        // the app that took the focus has not begun yet: it still loads
        if (byFocus && !heard) return restore
        val refused = when {
            mode == Mode.OFF -> Refusal.LEFT_ALONE
            now - at > RESUME_WITHIN_MS -> Refusal.TOO_LATE
            byMusic && !afterMusic -> Refusal.PRESS_ONLY
            else -> null
        }
        if (playing || refused != null) { forget(refused.takeIf { !playing }); return restore }
        if (byMusic) {
            val since = quietSince ?: now.also { quietSince = it }
            if (now - since < MUSIC_SILENCE_MS) return restore
        }
        forget()
        // not into a voice message: the end of the recording brings the radio back
        if (recording && !micOverridden) { micPausedAt = now; return restore }
        resumedAt = now
        return Action.RESUME
    }

    companion object {
        const val RESUME_WITHIN_MS = 10 * 60_000L
        /** so long nothing sounds after music before the radio comes back: a player changes its song faster */
        const val MUSIC_SILENCE_MS = 5_000L
        /** a sound later than this after the focus was taken is another story */
        const val HEARD_WITHIN_MS = 15_000L
        /** the focus lost again this soon after the radio came back; so many times in a row end the coming back */
        const val BOUNCE_MS = 3_000L
        const val MAX_BOUNCES = 3

        /**
         * The radio sounds or is about to: play is asked for and the stream is there, loads ([loaded]) or waits for its
         * next try ([retrying]). Not a recording that has ended or a dead station, and not a player that Android has
         * silenced for a while ([suppressed]): Android itself brings that one back.
         */
        fun wantsToPlay(playWhenReady: Boolean, suppressed: Boolean, loaded: Boolean, retrying: Boolean): Boolean =
            playWhenReady && !suppressed && (loaded || retrying)
    }
}
