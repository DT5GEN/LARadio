package app.smradio.playback

/** The sleep timer's end (D-130, moved out of PlaybackService): the sound fades out over the last [FADE_MS]. */
object SleepFade {
    const val FADE_MS = 15_000L

    fun volume(leftMs: Long): Float = if (leftMs <= FADE_MS) (leftMs.toFloat() / FADE_MS).coerceIn(0f, 1f) else 1f

    /** far from the end: until the fade starts (at most 30 s); while fading: often, for a smooth fade */
    fun nextCheckMs(leftMs: Long): Long = if (leftMs > FADE_MS + 1_000) minOf(leftMs - FADE_MS, 30_000L) else 250L
}
