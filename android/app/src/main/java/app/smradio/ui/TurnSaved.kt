package app.smradio.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.autoSaver
import androidx.compose.runtime.saveable.rememberSaveable

/**
 * A state that is still there after the phone is turned. A plain rememberSaveable is found again by its place in the
 * composition, and a section screen changes its place: in portrait it stands in [PortraitFrame], in landscape in
 * [LandscapeFrame]. So the state has a [name] of its own, one in the whole app.
 *
 * Compose advises against a key of one's own because it is not bound to the place: here that is what it is for. The
 * screens are not drawn twice at a time, and the names are not used in lists.
 */
@Suppress("DEPRECATION")
@Composable
internal fun <T> rememberTurnSaved(name: String, saver: Saver<T, out Any> = autoSaver(), init: () -> T): MutableState<T> =
    rememberSaveable(stateSaver = saver, key = name) { mutableStateOf(init()) }

/** The same for an object that has a [saver] for itself, a text field for one. */
@Suppress("DEPRECATION")
@Composable
internal fun <T : Any> rememberTurnSavedObject(name: String, saver: Saver<T, out Any>, init: () -> T): T =
    rememberSaveable(saver = saver, key = name, init = init)
