package app.smradio.ui.nav

import androidx.lifecycle.SavedStateHandle
import app.smradio.ui.nav.Destination.Genre
import app.smradio.ui.nav.Destination.Recordings
import app.smradio.ui.nav.Destination.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The back stack lives in a ViewModel, not in the composition: turning the phone (the activity is created again)
 * must not throw the user back to the station list (D-125), and after process death it comes back from the saved
 * state.
 */
class NavViewModelTest {
    @Test fun `starts on the home screen`() {
        assertNull(NavViewModel(SavedStateHandle()).stack.value.top)
    }

    @Test fun `open and back change the stack`() {
        val vm = NavViewModel(SavedStateHandle())
        vm.open(Settings)
        vm.open(Recordings)
        assertEquals(Recordings, vm.stack.value.top)
        vm.back()
        assertEquals(Settings, vm.stack.value.top)
    }

    @Test fun `the same ViewModel survives a rotation, so the open screen stays`() {
        val vm = NavViewModel(SavedStateHandle())
        vm.open(Recordings)
        // a rotation recreates the activity, not the ViewModel: the new activity reads the same stack
        assertEquals(Recordings, vm.stack.value.top)
    }

    @Test fun `after process death the stack comes back from the saved state`() {
        val handle = SavedStateHandle()
        NavViewModel(handle).apply { open(Genre("rock")); open(Recordings) }
        val restored = NavViewModel(SavedStateHandle(mapOf(NavViewModel.KEY to handle.get<String>(NavViewModel.KEY))))
        assertEquals(listOf(Genre("rock"), Recordings), restored.stack.value.entries)
    }

    @Test fun `the car with its lyrics comes back from the saved state`() {
        val handle = SavedStateHandle()
        NavViewModel(handle).apply { open(Destination.Lyrics); openCar() }
        val vm = NavViewModel(SavedStateHandle(mapOf(NavViewModel.KEY to handle.get<String>(NavViewModel.KEY))))
        assertEquals(true, vm.stack.value.carText)
        vm.showCarText(false)
        vm.leaveCar()
        assertNull(vm.stack.value.top)
    }

    @Test fun `changing the region drops the genre lists`() {
        val vm = NavViewModel(SavedStateHandle())
        vm.open(Genre("rock"))
        vm.open(Recordings)
        vm.withoutGenres()
        assertEquals(listOf(Recordings), vm.stack.value.entries)
    }
}
