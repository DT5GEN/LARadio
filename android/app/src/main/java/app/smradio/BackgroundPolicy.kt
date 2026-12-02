package app.smradio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Is the app on screen (an activity started)? One per process, in [AppContainer]; set by [MainActivity]. */
class AppVisibility {
    private val _visible = MutableStateFlow(false)
    val visible: StateFlow<Boolean> = _visible.asStateFlow()

    fun set(on: Boolean) { _visible.value = on }
}

/**
 * What may run while the app is folded away. Android closes an app that uses more than ~2 % of the CPU in the
 * background ("excessive CPU", seen in the log 02.12 16:42 with the radio on pause), so whatever is only for the
 * screen stops there; playback, recording and the weather (once in many minutes) go on.
 */
object BackgroundPolicy {
    /** checking stations opens a stream every 5 s, often through the VPN core — only while the app is on screen */
    fun healthScan(visible: Boolean) = visible

    /** looking up the lyrics of each new song ahead of time */
    fun lyricsAhead(visible: Boolean, inCar: Boolean) = visible && !inCar

    /** the player's bookkeeping tick (buffer, position, stats) */
    fun statsTickMs(playWhenReady: Boolean, visible: Boolean) = if (playWhenReady || visible) 1_000L else 10_000L
}
