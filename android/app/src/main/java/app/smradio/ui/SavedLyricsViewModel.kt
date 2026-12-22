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
import app.smradio.lyrics.LyricsRepository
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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A search in the whole lyrics database. */
data class LyricsSearchState(val query: String = "", val loading: Boolean = false, val hits: List<LyricsHit> = emptyList(), val error: UiText? = null)

/** A text opened for reading: from the saved list or [fromSearch]; [placed]: recordings shifted to it while reading. */
data class OpenedLyrics(val song: Song, val lyrics: Lyrics, val fromSearch: Boolean = false, val placed: Set<String> = emptySet())

/** The listener has chosen [lyrics] in the search; [retimed]: recordings whose kept shift was for another text. */
data class ChosenLyrics(val song: Song, val lyrics: Lyrics, val retimed: Set<String>)

/** "Saved lyrics": the star on the lyrics page, the saved list, the search in the database and the reader. */
class SavedLyricsViewModel(
    private val library: SavedLyricsLibrary,
    private val searcher: LyricsSearch,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    /** the recorded songs: a text stays with the recording when the star is taken off */
    private val recordings: () -> List<RecordedSong> = { emptyList() },
    /** what a recording shows before another text is chosen for it */
    private val texts: LyricsRepository = object : LyricsRepository { override suspend fun find(song: Song): Lyrics? = null },
) : ViewModel() {
    val saved: StateFlow<List<SavedLyrics>> = library.items

    private val _results = MutableStateFlow(LyricsSearchState())
    val results: StateFlow<LyricsSearchState> = _results.asStateFlow()

    private val _opened = MutableStateFlow<OpenedLyrics?>(null)
    val opened: StateFlow<OpenedLyrics?> = _opened.asStateFlow()

    private val _chosen = Channel<ChosenLyrics>(Channel.UNLIMITED)
    /** each choice once: the page of the song that plays and the shifts of its recordings follow it */
    val chosen: Flow<ChosenLyrics> = _chosen.receiveAsFlow()

    private var searchJob: Job? = null

    fun isSaved(song: Song, items: List<SavedLyrics>): Boolean = SavedLyrics.own(items, song) != null

    /** The star at a text found in the search: that very text becomes own, in place of the one kept for a recording. */
    fun choose(song: Song, lyrics: Lyrics) = choose(song, lyrics, placed = emptySet())

    private fun choose(song: Song, lyrics: Lyrics, placed: Set<String>) {
        viewModelScope.launch(io) {
            if (isSaved(song, library.items.value)) {
                toggleSave(song, lyrics)
                return@launch
            }
            val retimed = RecordedTexts.retimed(song, lyrics, recordings(), texts) - placed
            library.choose(SavedLyrics.of(song, lyrics, clock()))
            DebugLog.i("Lyrics", "выбран текст из поиска: ${song.artist} — ${song.title}")
            _chosen.send(ChosenLyrics(song, lyrics, retimed))
        }
    }

    /** The star on the page opened from the list or from the search. */
    fun toggleOpened() {
        val o = _opened.value ?: return
        if (o.fromSearch) choose(o.song, o.lyrics, o.placed) else toggleSave(o.song, o.lyrics)
    }

    /** The listener has shifted a recording to the opened text: this shift belongs to it. */
    fun placed(recordingId: String) {
        _opened.value = _opened.value?.let { it.copy(placed = it.placed + recordingId) }
    }

    /** The star on the page of the song that plays and in the saved list. */
    fun toggleSave(song: Song, lyrics: Lyrics) {
        viewModelScope.launch(io) {
            val kept = SavedLyrics.find(library.items.value, song)
            val rec = if (kept == null) null else RecordedTexts.recordingOf(song, recordings())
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

    fun open(hit: LyricsHit) { _opened.value = OpenedLyrics(hit.song, hit.lyrics, fromSearch = true) }
    fun open(item: SavedLyrics) { _opened.value = OpenedLyrics(item.song, item.lyrics) }

    companion object {
        private const val MIN_QUERY = 2

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SavedLyricsViewModel(
                    container.songs.savedLyrics, container.songs.lyricsSearch,
                    recordings = { RecLyricsKeeper.songs(container.recording.store.items.value) }, texts = container.songs.lyrics,
                )
            }
        }
    }
}
