package app.smradio.ui.nav

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Holds the [BackStack] outside the composition (D-125). It used to be a rememberSaveable inside the theme's
 * movable content, whose saved-state key changes with every new activity: a rotation threw the user back to the
 * station list. A ViewModel outlives the rotation; the [SavedStateHandle] brings the stack back after process death.
 */
class NavViewModel(private val handle: SavedStateHandle) : ViewModel() {
    private val _stack = MutableStateFlow(BackStack.decode(handle.get<String>(KEY).orEmpty()))
    val stack: StateFlow<BackStack> = _stack.asStateFlow()

    fun open(d: Destination) = set(_stack.value.open(d))
    fun toggle(d: Destination) = set(_stack.value.toggle(d))
    fun back() = set(_stack.value.back())
    fun openCar(readerSounds: Boolean = false) = set(_stack.value.openCar(readerSounds))
    fun showCarText(on: Boolean) = set(_stack.value.showCarText(on))
    fun leaveCar() = set(_stack.value.leaveCar())
    fun withoutGenres() = set(_stack.value.withoutGenres())
    fun changeGenre(id: String) = set(_stack.value.changeGenre(id))
    fun home() = set(_stack.value.home())
    fun goTo(d: Destination) = set(_stack.value.goTo(d))
    fun openGuest(id: String) = set(_stack.value.openGuest(id))
    fun leaveGuest() = set(_stack.value.leaveGuest())

    private fun set(s: BackStack) {
        _stack.value = s
        handle[KEY] = s.encode()
    }

    companion object {
        const val KEY = "nav"
    }
}
