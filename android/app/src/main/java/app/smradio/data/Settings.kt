package app.smradio.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Which stream of a station to prefer (docs/CONCEPT.md 5.3). AUTO = decided by network and stalls. */
enum class QualitySetting { AUTO, HIGH, MEDIUM, LOW }

/**
 * Buffer / reconnect profiles.
 * Live radio arrives in real time, so the cushion is mostly built by waiting [startMs] before the
 * first sound; the big protection against dropouts is [retries] + the stall watchdog.
 */
enum class BufferProfile(
    val startMs: Int,
    val rebufferMs: Int,
    val maxMs: Int,
    val maxBytes: Int,
    val retries: Int,
    val stallRestartMs: Long,
) {
    FAST(1_000, 2_000, 30_000, 8 shl 20, 3, 8_000L),
    NORMAL(2_500, 5_000, 120_000, 16 shl 20, 6, 12_000L),
    ROAD(6_000, 8_000, 600_000, 64 shl 20, 12, 15_000L),
}

data class Settings(
    val quality: QualitySetting = QualitySetting.AUTO,
    val buffer: BufferProfile = BufferProfile.NORMAL,
    /** CRT look: 0 off, 1 light (scan lines, glow, dark corners), 2 full (convex screen, noise, interference; Android 13+) */
    val crt: Int = 2,
    /** the band of interference and the jumps of the picture; null: not chosen, as the animations of the system */
    val crtBand: Boolean? = null,
    val crtJumps: Boolean? = null,
    /** "choose countries" on the home screen */
    val countriesButton: Boolean = true,
    /** the favourites of all countries together instead of the open one */
    val favoritesWorld: Boolean = false,
    /** REC mode: 0 = one song (stops at a track change / jingle / ad), 1 = continuous air until STOP, 2 = whole songs only */
    val recMode: Int = 2,
    /** debug mode: the event log replaces the level meter, quick log export */
    val debug: Boolean = false,
    /** background check of station availability (connect-only, one station every few seconds) */
    val healthScan: Boolean = true,
    /** hide stations that failed the last checks */
    val hideDead: Boolean = true,
    /** the lyrics page in landscape: letters 18 % bigger */
    val bigLyrics: Boolean = true,
)

/** In-process holder, shared by UI (writes) and PlaybackService (reads / observes). */
class SettingsController(initial: Settings) {
    private val _state = MutableStateFlow(initial)
    val state: StateFlow<Settings> = _state
    fun update(block: (Settings) -> Settings) { _state.value = block(_state.value) }
}

/** Sleep timer end time (epoch ms), null = off. The service owns the countdown. */
class SleepTimer : SleepControl {
    private val _endAtMs = MutableStateFlow<Long?>(null)
    override val endAtMs: StateFlow<Long?> = _endAtMs
    override fun start(minutes: Int) { _endAtMs.value = System.currentTimeMillis() + minutes * 60_000L }
    override fun cancel() { _endAtMs.value = null }
}
