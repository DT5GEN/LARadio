package app.smradio.ui

import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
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
import app.smradio.lyrics.Song
import app.smradio.lyrics.SongMatch
import app.smradio.lyrics.TappedClock
import app.smradio.lyrics.sameTimes
import app.smradio.playback.AirMoment
import app.smradio.playback.LiveStats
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
 * Lyrics screen: finds the text of the song that plays. The timing shift belongs to the current song only: on the
 * same station the needed shift differs from song to song, so every song starts without one.
 */
class LyricsViewModel(
    private val repo: LyricsRepository,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = { System.currentTimeMillis() },
    /** how often each hint over the text was acted on, kept between launches */
    private val hintCounter: HintCounter = HintCounter.None,
    /** the moment of the broadcast that is heard now ([app.smradio.playback.AirClock]) */
    private val air: () -> AirMoment = { AirMoment(null, now()) },
) : ViewModel() {
    private val _state = MutableStateFlow(LyricsState())
    val state: StateFlow<LyricsState> = _state.asStateFlow()

    private val _hints = MutableStateFlow(LyricsHints(hintCounter.get(LyricsHint.TAP), hintCounter.get(LyricsHint.LISTEN)))
    /** the hints over the text: each goes away after it was acted on [LyricsHints.USES] times */
    val hints: StateFlow<LyricsHints> = _hints.asStateFlow()

    fun hintUsed(hint: LyricsHint) {
        val uses = _hints.value.uses(hint)
        if (uses >= LyricsHints.USES) return
        _hints.value = _hints.value.with(hint, uses + 1)
        hintCounter.set(hint, uses + 1)
    }

    private val _offset = MutableStateFlow(0L)
    /** added to the song position: positive shows the lines earlier */
    val offsetMs: StateFlow<Long> = _offset.asStateFlow()

    /** the clock a tapped line has started, with the song and the station it belongs to */
    private class Kept(val song: Song, val station: String?, val clock: TappedClock) {
        fun of(other: Song) = SongMatch.same(song) == SongMatch.same(other)
    }

    private var kept: Kept? = null
    /** since when the name of the song has been gone, null: it is there */
    private var namelessSince: Long? = null

    private val _tapped = MutableStateFlow<TappedClock?>(null)
    /**
     * The place in the song when the radio does not give it, from the line the listener tapped: one for the lyrics page
     * and the car screen, and still there after a turn of the phone.
     */
    val tapped: StateFlow<TappedClock?> = _tapped.asStateFlow()

    /** the time [tapped] runs by */
    fun heardAt(): Long = air().atMs

    /** The line number [line] (from 0), [lineMs] into the song, is being sung. */
    fun tapLine(line: Int, lineMs: Long) {
        val song = _state.value.song ?: return
        val moment = air()
        keep(Kept(song, moment.station, TappedClock(lineMs, moment.atMs)))
        DebugLog.i("Lyrics", "часы от касания: строка ${line + 1}, песня ${song.artist} — ${song.title}")
    }

    fun shiftTapped(byMs: Long) {
        val k = kept ?: return
        keep(Kept(k.song, k.station, k.clock.shifted(byMs)))
        DebugLog.i("Lyrics", "сдвиг от касания: ${k.clock.shiftMs + byMs} мс")
    }

    private fun keep(k: Kept) {
        kept = k
        _tapped.value = k.clock
    }

    private fun dropTapped(why: String) {
        val k = kept ?: return
        DebugLog.i("Lyrics", "часы от касания сброшены: $why (были для ${k.song.artist} — ${k.song.title})")
        kept = null
        namelessSince = null
        _tapped.value = null
    }

    /** The clock goes with its song. The name may be gone for a moment (a reconnect): the same song goes on then. */
    private fun followSong(song: Song?) {
        val k = kept ?: return
        val since = namelessSince
        when {
            air().station != k.station -> dropTapped("другая станция")
            song == null -> {
                if (since == null) namelessSince = now()
                _tapped.value = null
            }
            !k.of(song) -> dropTapped("другая песня")
            since != null && now() - since > NAMELESS_MS -> dropTapped("названия не было ${(now() - since) / 1000} с")
            else -> {
                namelessSince = null
                _tapped.value = k.clock
            }
        }
    }

    private var job: Job? = null

    // a failing lookup of one song (a timeout through every proxy): the look-ahead waits longer after each failure
    private var failedSong: Song? = null
    private var failures = 0
    private var failedAt = 0L

    /**
     * The look-ahead loop (every second while on screen): like [load], but a song whose lookup failed is asked
     * again only after 30 s, then 2 min, then every 10 min (D-129). Opening the lyrics ([load]) asks at once.
     */
    fun loadAhead(song: Song?) {
        val cur = _state.value
        val waiting = song != null && song == cur.song && cur.error != null && song == failedSong &&
            now() - failedAt < retryAfterMs(failures)
        if (!waiting) load(song)
    }

    /** Called with the song that plays now (often, so the same song is loaded once; a failed load is retried). */
    fun load(song: Song?) {
        followSong(song)
        val cur = _state.value
        if (song == cur.song && cur.error == null && (song == null || cur.loading || cur.lyrics != null || cur.notFound)) return
        if (song != cur.song) _offset.value = 0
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
                if (failedSong == song) failedSong = null
                if (found == null) LyricsState(song, notFound = true) else LyricsState(song, lyrics = found)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (failedSong == song) failures++ else { failedSong = song; failures = 1 }
                failedAt = now()
                DebugLog.w("Lyrics", "${song.artist} — ${song.title}: ошибка ${e.message} · следующая попытка через ${retryAfterMs(failures) / 1000} с")
                LyricsState(song, error = e.userText(UiText.res(R.string.error_generic)))
            }
            if (_state.value.song == song) _state.value = next
        }
    }

    /** The listener has chosen [lyrics] for [song]: shown at once if it is the song on the page, however its name is written. */
    fun show(song: Song, lyrics: Lyrics) {
        val cur = _state.value.song ?: return
        if (SongMatch.same(cur) != SongMatch.same(song)) return
        job?.cancel()
        if (_state.value.lyrics?.sameTimes(lyrics) != true) {
            _offset.value = 0
            dropTapped("другой текст")
        }
        _state.value = LyricsState(cur, lyrics = lyrics)
    }

    fun shift(deltaMs: Long) = setOffset(_offset.value + deltaMs)

    /** Exact shift, e.g. from a tap on the line that is being sung. */
    fun setOffset(ms: Long) {
        _offset.value = ms.coerceIn(-MAX_SHIFT_MS, MAX_SHIFT_MS)
    }

    companion object {
        private const val MAX_SHIFT_MS = 120_000L

        /** a name gone for longer: the song may have ended and begun again */
        private const val NAMELESS_MS = 120_000L

        /** 30 s after the first failure, 2 min after the second, then 10 min */
        internal fun retryAfterMs(failures: Int): Long = when {
            failures <= 1 -> 30_000L
            failures == 2 -> 120_000L
            else -> 600_000L
        }

        fun factory(container: AppContainer, context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer { LyricsViewModel(
                container.songs.lyrics, hintCounter = PrefsHints(context), air = { LiveStats.air.heard(SystemClock.elapsedRealtime()) },
            ) }
        }
    }
}

/** The hints over the lyrics: tap a line you hear (timing), tap a paragraph to listen to it in the recording. */
enum class LyricsHint(val key: String) { TAP("tap"), LISTEN("listen") }

data class LyricsHints(val tap: Int = 0, val listen: Int = 0) {
    fun uses(hint: LyricsHint): Int = when (hint) {
        LyricsHint.TAP -> tap
        LyricsHint.LISTEN -> listen
    }
    fun shows(hint: LyricsHint): Boolean = uses(hint) < USES
    fun with(hint: LyricsHint, uses: Int): LyricsHints = when (hint) {
        LyricsHint.TAP -> copy(tap = uses)
        LyricsHint.LISTEN -> copy(listen = uses)
    }

    companion object {
        /** a hint goes away once the user has done what it says this many times */
        const val USES = 2
    }
}

/** Where the hint counts are kept. */
interface HintCounter {
    fun get(hint: LyricsHint): Int
    fun set(hint: LyricsHint, uses: Int)

    object None : HintCounter {
        override fun get(hint: LyricsHint) = 0
        override fun set(hint: LyricsHint, uses: Int) = Unit
    }
}

/** The hint counts in the app's private preferences (the same file and keys the screen used before). */
internal class PrefsHints(context: Context) : HintCounter {
    private val prefs = context.applicationContext.getSharedPreferences("lyrics-hints", Context.MODE_PRIVATE)
    override fun get(hint: LyricsHint): Int = prefs.getInt(hint.key, 0)
    override fun set(hint: LyricsHint, uses: Int) { prefs.edit { putInt(hint.key, uses) } }
}
