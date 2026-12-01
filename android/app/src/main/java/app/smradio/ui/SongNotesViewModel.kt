package app.smradio.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.AppContainer
import app.smradio.R
import app.smradio.ai.AiFallback
import app.smradio.ai.SongExplainer
import app.smradio.ai.SongNote
import app.smradio.ai.SongNotesStore
import app.smradio.ai.SongPrompts
import app.smradio.data.userText
import app.smradio.debug.DebugLog
import app.smradio.lyrics.SavedLyrics
import app.smradio.lyrics.Song
import app.smradio.text.UiText
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The answer shown over the lyrics: which one, for which song, the text or the error. [kind] null = closed. */
data class NoteState(
    val kind: SongPrompts.Kind? = null,
    val busy: Boolean = false,
    val note: SongNote? = null,
    val error: UiText? = null,
)

/** "The meaning of the song" and "the detailed analysis" on the lyrics page; answers are kept per song and language. */
class SongNotesViewModel(
    private val explainer: SongExplainer,
    private val store: SongNotesStore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _state = MutableStateFlow(NoteState())
    val state: StateFlow<NoteState> = _state.asStateFlow()

    /** at least one service is connected (otherwise the buttons are not shown) */
    val ready: Boolean get() = explainer.ready

    private var asked: Ask? = null
    private var job: Job? = null

    private data class Ask(val kind: SongPrompts.Kind, val song: Song, val lyrics: String?, val language: String) {
        val key get() = "${SavedLyrics.keyOf(song.artist, song.title)}|${kind.id}|$language"
    }

    fun show(kind: SongPrompts.Kind, song: Song, lyrics: String?, language: String) {
        val a = Ask(kind, song, lyrics, language)
        asked = a
        job?.cancel()
        val kept = store.get(a.key)
        if (kept != null) _state.value = NoteState(kind, note = kept) else ask(a)
    }

    /** Ask again (a better answer, or after an error); the new answer replaces the kept one. */
    fun again() {
        asked?.let { job?.cancel(); ask(it) }
    }

    fun close() {
        job?.cancel()
        _state.value = NoteState()
    }

    private fun ask(a: Ask) {
        _state.value = NoteState(a.kind, busy = true)
        job = viewModelScope.launch {
            try {
                val note = withContext(io) { explainer.explain(a.kind, a.song, a.lyrics, a.language).also { store.put(a.key, it) } }
                DebugLog.i("AI", "${a.kind.id}: ${a.song.artist} — ${a.song.title} · ответил ${note.service} (${note.model}), источников ${note.sources.size}")
                if (asked == a) _state.value = NoteState(a.kind, note = note)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                DebugLog.w("AI", "${a.kind.id}: ${a.song.artist} — ${a.song.title}: ${e.message}")
                if (asked == a) _state.value = NoteState(a.kind, error = errorText(e))
            }
        }
    }

    private fun errorText(e: Exception): UiText = when {
        e is AiFallback.AllFailed && e.errors.isEmpty() -> UiText.res(R.string.ai_none)
        e is AiFallback.AllFailed -> UiText.Join(
            listOf(UiText.res(R.string.ai_all_failed)) + e.errors.map { (p, err) -> UiText.Join(listOf(UiText.Raw("• ${p.name}:"), err.userText(UiText.res(R.string.error_generic)))) },
            "\n",
        )
        else -> e.userText(UiText.res(R.string.error_generic))
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SongNotesViewModel(container.songExplainer, container.songNotes) }
        }
    }
}
