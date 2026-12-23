package app.smradio.ui

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

/**
 * Is the app on screen ([app.smradio.AppVisibility], provided by RadioActivity). Screen loops (clock, lyrics,
 * marquee, progress) call [awaitOnScreen] each turn: folded away they sleep until the app is back instead of waking
 * every fraction of a second for nobody (D-131).
 */
val LocalOnScreen = staticCompositionLocalOf<StateFlow<Boolean>> { MutableStateFlow(true) }

/** returns at once on screen; otherwise suspends, without polling, until the app is on screen again */
suspend fun StateFlow<Boolean>.awaitOnScreen() {
    if (!value) first { it }
}
