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
import app.smradio.lyrics.LyricsRepository
import app.smradio.lyrics.OffsetStore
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

/** What the lyrics screen shows for [song]. */
data class LyricsState(
    val song: Song? = null,
    val loading: Boolean = false,
    val lyrics: Lyrics? = null,
    val notFound: Boolean = false,
    val error: UiText? = null,
)

/**
 * Lyrics screen: finds the text of the song that plays. The timing shift the user sets is kept for the station
 * (its titles come late by about the same time for every song) and used for its next songs.
 */
class LyricsViewModel(
    private val repo: LyricsRepository,
    private val offsets: OffsetStore = OffsetStore.None,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _state = MutableStateFlow(LyricsState())
    val state: StateFlow<LyricsState> = _state.asStateFlow()

    private val _offset = MutableStateFlow(0L)
    /** added to the song position: positive shows the lines earlier */
    val offsetMs: StateFlow<Long> = _offset.asStateFlow()

    private var job: Job? = null
    /** the station of the current song (null: a saved recording, its position is exact) */
    private var station: String? = null

    /** Called with the song that plays now (often, so the same song is loaded once; a failed load is retried). */
    fun load(song: Song?, station: String? = null) {
        val cur = _state.value
        if (song == cur.song && cur.error == null && (song == null || cur.loading || cur.lyrics != null || cur.notFound)) return
        if (song != cur.song) {
            this.station = station
            _offset.value = station?.let { offsets.get(it) } ?: 0
        }
        job?.cancel()
        if (song == null) {
            _state.value = LyricsState()
            return
        }
        _state.value = LyricsState(song = song, loading = true)
        job = viewModelScope.launch {
            val next = try {
                val found = withContext(io) { repo.find(song) }
                DebugLog.i("Lyrics", "${song.artist} — ${song.title}: " + when {
                    found == null -> "нет в базе"
                    found.lines.isNotEmpty() -> "строк с временем ${found.lines.size}"
                    else -> "текст без времени"
                })
                if (found == null) LyricsState(song, notFound = true) else LyricsState(song, lyrics = found)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DebugLog.w("Lyrics", "${song.artist} — ${song.title}: ошибка ${e.message}")
                LyricsState(song, error = e.userText(UiText.res(R.string.error_generic)))
            }
            if (_state.value.song == song) _state.value = next
        }
    }

    fun shift(deltaMs: Long) = setOffset(_offset.value + deltaMs)

    /** Exact shift, e.g. from a tap on the line that is being sung. */
    fun setOffset(ms: Long) {
        _offset.value = ms.coerceIn(-MAX_SHIFT_MS, MAX_SHIFT_MS)
        station?.let { offsets.put(it, _offset.value) }
    }

    companion object {
        private const val MAX_SHIFT_MS = 120_000L

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { LyricsViewModel(container.lyrics, container.lyricsOffsets) }
        }
    }
}
