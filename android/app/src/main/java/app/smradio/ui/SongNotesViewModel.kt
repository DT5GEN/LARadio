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
import app.smradio.lyrics.Song
import app.smradio.text.UiText
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * [kind] null = no answer open. The buttons read [pending] (the request runs: the gem turns), [ready] (the answer is
 * kept: the gem glows) and [failed] (why it did not come). Keys are [SongNotesViewModel.keyOf].
 */
data class NoteState(
    val kind: SongPrompts.Kind? = null,
    val busy: Boolean = false,
    val note: SongNote? = null,
    val error: UiText? = null,
    val pending: Set<String> = emptySet(),
    val ready: Set<String> = emptySet(),
    val failed: Map<String, UiText> = emptyMap(),
)

/**
 * "The meaning of the song" and "the detailed analysis" on the lyrics page. A tap starts the request in the
 * background and the page stays as it is: an answer may take a minute or two (free models are often busy), and
 * closing the answer or the page does not stop it. When ready, the button glows and the next tap opens the
 * answer — or it opens by itself if the user chose so ([autoOpen]) and nothing else is open. Answers are kept per
 * song, kind and language.
 */
class SongNotesViewModel(
    private val explainer: SongExplainer,
    private val store: SongNotesStore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val autoOpen: () -> Boolean = { false },
) : ViewModel() {
    private val _state = MutableStateFlow(NoteState())
    val state: StateFlow<NoteState> = _state.asStateFlow()

    /** at least one service is connected (otherwise the buttons are not shown) */
    val ready: Boolean get() = explainer.ready

    private data class Ask(val kind: SongPrompts.Kind, val song: Song, val lyrics: String?, val language: String) {
        val key get() = keyOf(kind, song, language)
    }

    /** the answer open now, to ask it again */
    private var opened: Ask? = null
    /** the song on the page, for opening an answer by itself */
    private var onPage: Pair<Song, String>? = null

    /** The page shows [song]: light the buttons of the answers kept for it. */
    fun check(song: Song, language: String) {
        onPage = song to language
        val kept = SongPrompts.Kind.entries.map { keyOf(it, song, language) }.filter { store.get(it) != null }
        if (kept.isNotEmpty()) _state.update { it.copy(ready = it.ready + kept) }
    }

    /** The button: open the answer if it is there (or why it failed), start the request otherwise. */
    fun request(kind: SongPrompts.Kind, song: Song, lyrics: String?, language: String) {
        // the button is on the page of this song
        onPage = song to language
        val a = Ask(kind, song, lyrics, language)
        val key = a.key
        val s = _state.value
        when {
            key in s.pending -> Unit
            s.failed[key] != null -> { opened = a; _state.update { it.copy(kind = kind, note = null, error = s.failed[key], busy = false) } }
            else -> {
                val kept = store.get(key)
                if (kept != null) {
                    opened = a
                    _state.update { it.copy(kind = kind, note = kept, error = null, busy = false, ready = it.ready + key) }
                } else ask(a)
            }
        }
    }

    /** Ask again (a better answer, or after an error); the answer closes, the button shows the new request. */
    fun again() {
        val a = opened ?: return
        close()
        ask(a)
    }

    /** Closes the answer; a request still running goes on. */
    fun close() {
        _state.update { it.copy(kind = null, note = null, error = null, busy = false) }
    }

    private fun ask(a: Ask) {
        val key = a.key
        _state.update { it.copy(pending = it.pending + key, failed = it.failed - key) }
        viewModelScope.launch {
            try {
                val note = withContext(io) { explainer.explain(a.kind, a.song, a.lyrics, a.language).also { store.put(key, it) } }
                DebugLog.i("AI", "${a.kind.id}: ${a.song.artist} — ${a.song.title} · ответил ${note.service} (${note.model}), источников ${note.sources.size}")
                _state.update { it.copy(pending = it.pending - key, ready = it.ready + key) }
                val here = onPage?.let { (song, lang) -> keyOf(a.kind, song, lang) == key } ?: false
                if (autoOpen() && here && _state.value.kind == null) {
                    opened = a
                    _state.update { it.copy(kind = a.kind, note = note, error = null) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                DebugLog.w("AI", "${a.kind.id}: ${a.song.artist} — ${a.song.title}: ${e.message}")
                val why = errorText(e)
                _state.update { it.copy(pending = it.pending - key, failed = it.failed + (key to why)) }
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
        /** the same key the notification button uses ([app.smradio.ai.SongNoteKey]) */
        fun keyOf(kind: SongPrompts.Kind, song: Song, language: String) = app.smradio.ai.SongNoteKey.of(kind, song, language)

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SongNotesViewModel(container.songExplainer, container.songNotes, autoOpen = { container.aiConfig.config.value.autoOpen }) }
        }
    }
}
