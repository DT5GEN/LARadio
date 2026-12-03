package app.smradio.playback

/**
 * What the radio does when another app plays sound without asking for audio focus (a YouTube or Telegram video
 * often does not ask; then Android tells the radio nothing and both play at full volume — "too selfish", D-122).
 * The service watches the system's list of active players and calls [onChange]; this class remembers whether it
 * ducked or paused the radio, so it undoes only its own action. Plain Kotlin, times in milliseconds.
 */
class OtherAudio {
    enum class Mode {
        /** quieter ([DUCK_VOLUME]) while the other app plays */
        DUCK,
        /** pause, and play again if the other app stops within [RESUME_WITHIN_MS] */
        PAUSE,
        OFF;

        companion object {
            fun of(name: String?): Mode = entries.firstOrNull { it.name == name } ?: DUCK
        }
    }

    enum class Action { DUCK, RESTORE, PAUSE, RESUME, NONE }

    private var ducked = false
    private var pausedAt: Long? = null
    /** the listener started the radio again while the other app played: leave it until that app stops */
    private var overridden = false

    fun onChange(mode: Mode, othersPlaying: Boolean, playing: Boolean, now: Long): Action {
        if (!othersPlaying) {
            overridden = false
            if (ducked) { ducked = false; return Action.RESTORE }
            val at = pausedAt ?: return Action.NONE
            pausedAt = null
            return if (!playing && now - at <= RESUME_WITHIN_MS) Action.RESUME else Action.NONE
        }
        if (mode != Mode.DUCK && ducked) { ducked = false; return Action.RESTORE }
        return when (mode) {
            Mode.OFF -> Action.NONE
            Mode.DUCK -> if (playing && !ducked) { ducked = true; Action.DUCK } else Action.NONE
            Mode.PAUSE -> when {
                pausedAt != null && playing -> { pausedAt = null; overridden = true; Action.NONE }
                playing && !overridden && pausedAt == null -> { pausedAt = now; Action.PAUSE }
                else -> Action.NONE
            }
        }
    }

    companion object {
        const val DUCK_VOLUME = 0.2f
        const val RESUME_WITHIN_MS = 10 * 60_000L
    }
}
