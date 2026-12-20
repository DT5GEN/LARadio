package app.smradio.playback

/**
 * What the radio does when another app plays sound without asking for audio focus (a YouTube or Telegram video
 * often does not ask; then Android tells the radio nothing and both play at full volume — "too selfish", D-122).
 * The service watches the system's list of active players and calls [onChange]; this class remembers whether it
 * ducked or paused the radio, so it undoes only its own action. Apps that do ask for the focus for good pause the
 * player through Android: after a voice message or a video the radio comes back ([onFocusLost]), after music it does
 * not — two players must not fight for the sound (D-174). Plain Kotlin, ms.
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

    private var ducked = false
    private var pausedAt: Long? = null
    /** the pause came with a lost focus; the sound that took it has been heard since */
    private var byFocus = false
    private var heard = false
    /** how many foreign sounds were there when the listener pressed play: he agreed to them, only new ones count */
    private var accepted = 0
    private var resumedAt: Long? = null
    private var bounces = 0

    /** a lost focus waits for the end of the sound that took it (a voice at the ear counts as a sound then) */
    val waiting: Boolean get() = byFocus && pausedAt != null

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
        // taken back right after every resume: the other app wants the sound for itself
        pausedAt = if (bounces >= MAX_BOUNCES) null else now
    }

    /** A foreign sound that is not music has just begun: noted at once, a short message ends before it settles. */
    fun onForeignVoice(now: Long) {
        if (waiting && now - (pausedAt ?: now) <= HEARD_WITHIN_MS) heard = true
    }

    /**
     * The listener pressed play: from now on the radio is his choice. Nothing waits to resume it, and the [others]
     * sounds that are there already are no reason to pause or to play quieter.
     */
    fun onUserPlay(others: Int) {
        pausedAt = null
        byFocus = false
        bounces = 0
        resumedAt = null
        accepted = others
        if (micPausedAt != null) { micPausedAt = null; micOverridden = true }
    }

    private var micPausedAt: Long? = null
    private var micOverridden = false

    /**
     * Another app records with the microphone (a Telegram voice message; Telegram does not ask for audio focus, so
     * Android tells the radio nothing). Quieter is not enough — the music would get into the message — so the radio
     * pauses in every mode but [Mode.OFF] and plays again when the recording ends within [RESUME_WITHIN_MS]
     * (D-128). A radio the listener had paused stays paused; one he starts again during the recording is left alone.
     */
    fun onRecording(mode: Mode, recording: Boolean, playing: Boolean, now: Long): Action {
        if (!recording) {
            micOverridden = false
            val at = micPausedAt ?: return Action.NONE
            micPausedAt = null
            return if (mode != Mode.OFF && !playing && now - at <= RESUME_WITHIN_MS) Action.RESUME else Action.NONE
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
     * player, another radio), not a video or a voice. [Action.RESUME] also means full volume.
     */
    fun onChange(mode: Mode, others: Int, playing: Boolean, now: Long, music: Boolean = false): Action {
        accepted = minOf(accepted, others)
        if (others <= accepted) return quiet(playing, now)
        val ducking = mode == Mode.DUCK || mode == Mode.DUCK_QUIET
        if (waiting) {
            if (music) pausedAt = null else onForeignVoice(now)
            if (!heard) pausedAt = null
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
    private fun quiet(playing: Boolean, now: Long): Action {
        val restore = if (ducked) Action.RESTORE else Action.NONE
        ducked = false
        val at = pausedAt ?: return restore
        // the app that took the focus has not begun yet: it still loads
        if (byFocus && !heard) return restore
        pausedAt = null
        if (playing || now - at > RESUME_WITHIN_MS) return restore
        resumedAt = now
        return Action.RESUME
    }

    companion object {
        const val RESUME_WITHIN_MS = 10 * 60_000L
        /** a sound later than this after the focus was taken is another story */
        const val HEARD_WITHIN_MS = 15_000L
        /** the focus lost again this soon after the radio came back; so many times in a row end the coming back */
        const val BOUNCE_MS = 3_000L
        const val MAX_BOUNCES = 3
    }
}
