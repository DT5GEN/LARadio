package app.smradio.playback

/**
 * What the radio does when another app plays sound without asking for audio focus (a YouTube or Telegram video
 * often does not ask; then Android tells the radio nothing and both play at full volume — "too selfish", D-122).
 * The service watches the system's list of active players and calls [onChange]; this class remembers whether it
 * ducked or paused the radio, so it undoes only its own action. Apps that do ask for the focus for good (a voice
 * message) pause the player through Android; [onFocusLost] makes that pause come back too. Plain Kotlin, ms.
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
            fun of(name: String?): Mode = entries.firstOrNull { it.name == name } ?: DUCK
        }
    }

    enum class Action { DUCK, RESTORE, PAUSE, RESUME, NONE }

    private var ducked = false
    private var pausedAt: Long? = null
    /** the listener started the radio again while the other app played: leave it until that app stops */
    private var overridden = false

    /**
     * Another app took the audio focus for good (a Telegram voice message does) and the player paused itself: like
     * our own pause, the radio plays again if that sound ends within [RESUME_WITHIN_MS] — unless the mode is off or
     * the radio was not playing ([wasPlaying] false: the listener had paused it).
     */
    fun onFocusLost(mode: Mode, wasPlaying: Boolean, now: Long) {
        // Android reports a focus loss also to a player the listener had already paused: that pause is the listener's
        if (mode != Mode.OFF && wasPlaying) pausedAt = now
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

    fun onChange(mode: Mode, othersPlaying: Boolean, playing: Boolean, now: Long): Action {
        if (!othersPlaying) {
            overridden = false
            if (ducked) { ducked = false; return Action.RESTORE }
            val at = pausedAt ?: return Action.NONE
            pausedAt = null
            return if (!playing && now - at <= RESUME_WITHIN_MS) Action.RESUME else Action.NONE
        }
        val ducking = mode == Mode.DUCK || mode == Mode.DUCK_QUIET
        if (!ducking && ducked) { ducked = false; return Action.RESTORE }
        return when (mode) {
            Mode.OFF -> Action.NONE
            Mode.DUCK, Mode.DUCK_QUIET -> if (playing && !ducked) { ducked = true; Action.DUCK } else Action.NONE
            Mode.PAUSE -> when {
                pausedAt != null && playing -> { pausedAt = null; overridden = true; Action.NONE }
                playing && !overridden && pausedAt == null -> { pausedAt = now; Action.PAUSE }
                else -> Action.NONE
            }
        }
    }

    companion object {
        const val RESUME_WITHIN_MS = 10 * 60_000L
    }
}
