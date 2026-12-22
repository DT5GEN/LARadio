package app.smradio.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.AppContainer
import app.smradio.debug.DebugLog
import app.smradio.lyrics.RecLyricsKeeper
import app.smradio.lyrics.SavedLyrics
import app.smradio.lyrics.SongMatch
import app.smradio.playback.rec.RecSearch
import app.smradio.playback.rec.Recording
import app.smradio.playback.rec.RecordingLibrary
import app.smradio.schedule.PlanStore
import app.smradio.schedule.RecPlan
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** "Records" and "Schedule" screens: the list of saved recordings and the planned recordings. Playback is the player's. */
class RecordingsViewModel(
    private val library: RecordingLibrary,
    private val schedule: PlanStore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** scheduled recordings running now (D-135) */
    private val shows: app.smradio.schedule.RunningShows = app.smradio.schedule.RunningShows(),
    lyrics: StateFlow<List<SavedLyrics>> = MutableStateFlow(emptyList()),
    work: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    val recordings: StateFlow<List<Recording>> = library.items
    val plans: StateFlow<List<RecPlan>> = schedule.items

    /** The words of the recorded songs by recording id, ready for [RecSearch]; made while the search is open. */
    val words: StateFlow<Map<String, String>> = combine(library.items, lyrics, ::wordsOf)
        .flowOn(work).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private fun wordsOf(recs: List<Recording>, saved: List<SavedLyrics>): Map<String, String> {
        // own texts last: they win
        val texts = saved.sortedByDescending { it.auto }.associateBy { SongMatch.same(it.song) }
        return RecLyricsKeeper.songs(recs).mapNotNull { r ->
            val s = texts[SongMatch.same(r.song)] ?: return@mapNotNull null
            r.id to RecSearch.plain(s.lines.joinToString("\n") { it.text }.ifBlank { s.plain.orEmpty() })
        }.toMap()
    }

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
            initializer { RecordingsViewModel(container.recording.store, container.recording.schedule, shows = container.recording.runningShows, lyrics = container.songs.savedLyrics.items) }
        }
    }
}
