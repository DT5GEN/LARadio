package app.smradio.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.AppContainer
import app.smradio.debug.DebugLog
import app.smradio.playback.rec.Recording
import app.smradio.playback.rec.RecordingLibrary
import app.smradio.schedule.PlanStore
import app.smradio.schedule.RecPlan
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** "Records" and "Schedule" screens: the list of saved recordings and the planned recordings. Playback is the player's. */
class RecordingsViewModel(
    private val library: RecordingLibrary,
    private val schedule: PlanStore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** scheduled recordings running now (D-135) */
    private val shows: app.smradio.schedule.RunningShows = app.smradio.schedule.RunningShows(),
) : ViewModel() {
    val recordings: StateFlow<List<Recording>> = library.items
    val plans: StateFlow<List<RecPlan>> = schedule.items

    private val _search = MutableStateFlow<String?>(null)
    /** What is looked for in the recordings; null: the search is closed. Here, so that a turn of the phone keeps it. */
    val search: StateFlow<String?> = _search.asStateFlow()

    fun setSearch(query: String?) {
        if ((query == null) != (_search.value == null)) DebugLog.i("UI", "поиск записей: ${if (query == null) "закрыт" else "открыт"}")
        _search.value = query
    }

    fun delete(r: Recording) {
        viewModelScope.launch(io) { library.remove(r.id) }
    }

    val running: StateFlow<List<app.smradio.schedule.RunningShow>> = shows.running

    fun addPlan(plan: RecPlan) = schedule.add(plan)
    fun updatePlan(plan: RecPlan) = schedule.update(plan)
    fun deletePlan(plan: RecPlan) = schedule.remove(plan.id)
    fun togglePlan(plan: RecPlan) = schedule.setEnabled(plan.id, !plan.enabled)

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { RecordingsViewModel(container.recording.store, container.recording.schedule, shows = container.recording.runningShows) }
        }
    }
}
