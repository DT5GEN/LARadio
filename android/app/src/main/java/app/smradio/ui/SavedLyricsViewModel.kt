package app.smradio.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.AppContainer
import app.smradio.R
import app.smradio.data.userText
import app.smradio.debug.DebugLog
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.LyricsHit
import app.smradio.lyrics.LyricsSearch
import app.smradio.lyrics.RecLyricsKeeper
import app.smradio.lyrics.RecordedSong
import app.smradio.lyrics.RecordedTexts
import app.smradio.lyrics.SavedLyrics
import app.smradio.lyrics.SavedLyricsLibrary
import app.smradio.lyrics.Song
import app.smradio.text.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A search in the whole lyrics database. */
data class LyricsSearchState(val query: String = "", val loading: Boolean = false, val hits: List<LyricsHit> = emptyList(), val error: UiText? = null)

/** A text opened for reading (from the saved list or from the search). */
data class OpenedLyrics(val song: Song, val lyrics: Lyrics)

/** "Saved lyrics": the star on the lyrics page, the saved list, the search in the database and the reader. */
class SavedLyricsViewModel(
    private val library: SavedLyricsLibrary,
    private val searcher: LyricsSearch,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    /** the recording of a song: its text stays with it when the star is taken off */
    private val recordingOf: (Song) -> RecordedSong? = { null },
) : ViewModel() {
    val saved: StateFlow<List<SavedLyrics>> = library.items

    private val _results = MutableStateFlow(LyricsSearchState())
    val results: StateFlow<LyricsSearchState> = _results.asStateFlow()

    private val _opened = MutableStateFlow<OpenedLyrics?>(null)
    val opened: StateFlow<OpenedLyrics?> = _opened.asStateFlow()

    private var searchJob: Job? = null

    fun isSaved(song: Song, items: List<SavedLyrics>): Boolean = SavedLyrics.own(items, song) != null

    fun toggleSave(song: Song, lyrics: Lyrics) {
        viewModelScope.launch(io) {
            val kept = SavedLyrics.find(library.items.value, song)
            val rec = if (kept == null) null else recordingOf(song)
            if (kept != null && kept.auto) {
                // the text of a recording becomes own as it is, whatever version is on the screen: the recording is timed by it
                library.save(kept.copy(auto = false, savedAt = clock()))
                DebugLog.i("Lyrics", "текст записи отмечен звездой: ${song.artist} — ${song.title}")
            } else if (kept != null && rec != null) {
                library.save(kept.copy(auto = true, durationSec = rec.song.durationSec))
                DebugLog.i("Lyrics", "звезда снята, текст остаётся при записи: ${song.artist} — ${song.title}")
            } else if (kept != null) {
                library.remove(kept.key)
                DebugLog.i("Lyrics", "убран из сохранённых: ${song.artist} — ${song.title}")
            } else {
                library.save(SavedLyrics.of(song, lyrics, clock()))
                DebugLog.i("Lyrics", "сохранён текст: ${song.artist} — ${song.title}")
            }
        }
    }

    fun search(query: String) {
        val q = query.trim()
        searchJob?.cancel()
        if (q.length < MIN_QUERY) {
            _results.value = LyricsSearchState(query = query)
            return
        }
        _results.value = LyricsSearchState(query = query, loading = true)
        searchJob = viewModelScope.launch {
            _results.value = try {
                LyricsSearchState(query = query, hits = withContext(io) { searcher.search(q) })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DebugLog.w("Lyrics", "поиск «$q»: ${e.message}")
                LyricsSearchState(query = query, error = e.userText(UiText.res(R.string.error_generic)))
            }
        }
    }

    fun open(hit: LyricsHit) { _opened.value = OpenedLyrics(hit.song, hit.lyrics) }
    fun open(item: SavedLyrics) { _opened.value = OpenedLyrics(item.song, item.lyrics) }

    companion object {
        private const val MIN_QUERY = 2

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SavedLyricsViewModel(
                    container.songs.savedLyrics, container.songs.lyricsSearch,
                    recordingOf = { RecordedTexts.recordingOf(it, RecLyricsKeeper.songs(container.recording.store.items.value)) },
                )
            }
        }
    }
}
