package app.smradio.ui

import app.smradio.playback.OwnRecordings
import app.smradio.playback.OfflineOffer
import app.smradio.playback.rec.RecPress
import app.smradio.text.SearchWords
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.AppContainer
import app.smradio.data.Catalog
import app.smradio.data.ListenerPrefs
import app.smradio.data.SettingsRepository
import app.smradio.data.Station
import app.smradio.data.StationCatalog
import app.smradio.debug.DebugLog
import app.smradio.lyrics.Song
import app.smradio.lyrics.TrackName
import app.smradio.playback.LiveStats
import app.smradio.playback.MediaIds
import app.smradio.playback.SessionExtras
import app.smradio.playback.StationSearch
import app.smradio.playback.dsp.EqState
import app.smradio.playback.dsp.Equalizer
import app.smradio.playback.rec.RecMeta
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.RecState
import app.smradio.playback.rec.Recording
import app.smradio.playback.rec.RecordingLibrary
import app.smradio.playback.rec.SongRecorder
import app.smradio.text.UiText
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlayerUi(
    val stationId: String? = null,
    val stationName: String? = null,
    val track: String? = null,
    val isPlaying: Boolean = false,
    val buffering: Boolean = false,
    val failed: Boolean = false,
    val reconnecting: Boolean = false,
    val offline: Boolean = false,
    /** e.g. "128K · AAC · ВЫС" */
    val info: UiText = UiText.Raw(""),
    /** seconds behind the live broadcast (paused or playing from the buffer); 0 = on air */
    val behindSec: Int = 0,
    /** while paused: seconds of the broadcast the full buffer could not keep */
    val missedSec: Int = 0,
    /** the controls currently belong to a saved recording, not to the radio */
    val fromRecording: Boolean = false,
    /** the radio is switched off (play held long, D-153): nothing plays or loads */
    val off: Boolean = false,
    /** no network: the recordings are offered; it is back while they play: the radio (D-229) */
    val offer: OfflineOffer.Offer = OfflineOffer.Offer.NONE,
)

/**
 * The player: the station or saved recording in the media session, the play controls, REC and the equalizer.
 * Everything comes in through interfaces, so it is tested on the JVM with fakes ([PlayerViewModelTest]).
 * The station check and the log live in [DiagnosticsViewModel].
 */
class PlayerViewModel(
    private val session: PlayerSession,
    private val stations: StationCatalog,
    private val prefs: ListenerPrefs,
    private val recorder: SongRecorder,
    private val equalizer: Equalizer,
    private val settings: SettingsRepository,
    private val recordings: RecordingLibrary,
    private val shuffleFlag: Flag,
    /** is the app on screen: the progress bar of a recording is not updated in the background (D-131) */
    private val visible: StateFlow<Boolean>,
    io: CoroutineDispatcher = Dispatchers.IO,
    /** once at start, off the main thread: old recordings pruned and checked */
    housekeeping: suspend () -> Unit = {},
    /** the words of a request by voice; asked for only when there is one */
    private val words: () -> StationSearch.Words = { StationSearch.Words() },
    /** files of the listener's own, played as recordings (D-237) */
    val opened: StateFlow<List<Recording>> = MutableStateFlow(emptyList()),
) : ViewModel() {
    /** a yes/no kept between launches */
    interface Flag {
        fun get(): Boolean
        fun set(on: Boolean)
    }

    val catalog: StateFlow<Catalog> = stations.catalog
    val favorites: Flow<Set<String>> = prefs.favorites
    val region: Flow<String> = prefs.region
    val selectedRegions: Flow<List<String>> = prefs.selectedRegions
    val rec: StateFlow<RecState> = recorder.state
    /** a saved recording playing in the session (id "rec:…"), shown in the bottom panel instead of the radio */
    private val _recPlay = MutableStateFlow(RecPlayState())
    val recPlay: StateFlow<RecPlayState> = _recPlay.asStateFlow()
    val eq: StateFlow<EqState> = equalizer.state
    val bufferedSec: StateFlow<Int> = LiveStats.bufferedSec

    private val _ui = MutableStateFlow(PlayerUi())
    val ui: StateFlow<PlayerUi> = _ui.asStateFlow()

    /** play controls as commands (unit-tested); null until the session is connected */
    private var actions: PlaybackActions? = null
    private var extras = SessionExtras()

    init {
        viewModelScope.launch { stations.refresh() }
        viewModelScope.launch(io) { housekeeping() }
        viewModelScope.launch {
            // position of a playing recording for the progress bar
            while (true) {
                visible.awaitOnScreen()
                delay(PROGRESS_TICK_MS)
                if (_recPlay.value.playing) sync()
            }
        }
        viewModelScope.launch { LiveStats.behindSec.collect { sec -> _ui.update { it.copy(behindSec = sec) } } }
        viewModelScope.launch { LiveStats.missedSec.collect { sec -> _ui.update { it.copy(missedSec = sec) } } }
        session.connect(
            onChange = ::sync,
            onExtras = { extras = it; sync() },
            onReady = { a -> actions = a; sync(); waiting?.let { waiting = null; playOpened(it) }; restoreLastStation() },
        )
    }

    private fun sync() {
        val s = session.snapshot() ?: return
        _recPlay.value = PlayerUiMap.recPlay(s)
        _ui.value = PlayerUiMap.ui(s, extras, actions?.isOff() == true, LiveStats.behindSec.value, LiveStats.missedSec.value)
    }

    /** The user acted: a station's old error is not shown any more. */
    private fun clearError() { extras = extras.copy(errorStationId = null) }

    /**
     * After process death the player is empty: put the last station back, paused. Not prepared, so nothing is
     * downloaded until ▶ (togglePlay prepares an idle player).
     */
    private fun restoreLastStation() {
        val a = actions ?: return
        viewModelScope.launch {
            val last = prefs.lastPlayed.first() ?: return@launch
            val plan = last.restore(playableIds()) ?: return@launch
            val isRec = MediaIds.isRecording(last.stationId)
            DebugLog.i("UI", "восстановлено после перезапуска: ${last.stationId} (на паузе${if (isRec) ", ${last.positionMs / 1000} с" else ""})")
            a.putBack(plan, if (isRec && last.positionMs > 0) last.positionMs else null)
        }
    }

    private fun playableIds(): Set<String> =
        stations.full.stations.map { it.id }.toSet() + recordings.items.value.map { MediaIds.recording(it.id) }

    /** Play [station] inside [playlist] so that prev/next buttons switch stations within the list. */
    fun play(station: Station, playlist: List<Station>) {
        val a = actions ?: run { DebugLog.e("UI", "нажата станция «${station.name}», но плеер ещё не подключён"); return }
        val ids = playlist.filter { it.playable }.map { it.id }
        DebugLog.i("UI", "НАЖАТА станция ${station.id} «${station.name}» · список ${ids.size} · индекс ${ids.indexOf(station.id)} · сейчас играет ${_ui.value.stationId}")
        clearError()
        if (!a.playList(ids, station.id)) DebugLog.e("UI", "станции нет в списке — команда не отправлена")
    }

    /** "Play Power 106" from the voice assistant: the best match, inside its genre so ⏮ ⏭ keep working. */
    fun playFromSearch(query: String) {
        val all = stations.full.stations
        val station = StationSearch.best(query, all, words())
        DebugLog.i("UI", "голосовой запрос «$query» → ${station?.let { "${it.id} «${it.name}»" } ?: "ничего не найдено"}")
        if (station == null) {
            if (query.isBlank() && !_ui.value.isPlaying) togglePlay()
            return
        }
        playInGenre(station)
    }

    /** Among the stations of its genre in its country, so ⏮ ⏭ have where to go. */
    fun playInGenre(station: Station) {
        val genre = station.genres.firstOrNull()
        play(station, stations.full.stations.filter { it.playable && (genre == null || genre in it.genres) && it.region == station.region })
    }

    /** hidden ones too */
    fun station(id: String?): Station? = stations.full.stations.find { it.id == id }

    /** What a switch to another station would do to the recording that runs now. */
    fun recWhenSwitched(): RecPress.Switched? = recorder.switched()

    fun togglePlay() {
        val a = actions ?: return
        val u = _ui.value
        DebugLog.i("UI", "нажата кнопка ▶/⏸ (играет=${u.isPlaying}, переподключение=${u.reconnecting}, нет сети=${u.offline})")
        clearError()
        a.toggleRadio(u.reconnecting, u.offline)
    }

    /** Hold on ▶/⏸: reconnect and continue from the live broadcast instead of the buffered past. */
    fun goLive() {
        val a = actions ?: return
        DebugLog.i("UI", "удержание ▶: в прямой эфир (отставание ${_ui.value.behindSec} с)")
        clearError()
        a.goLive()
    }

    /** Play held long: the radio is switched off; a song being recorded is saved first. */
    fun powerOff() {
        val a = actions ?: return
        DebugLog.i("UI", "долгое удержание ▶: радио выключено")
        if (recorder.state.value.recording) recorder.toggle(null)
        clearError()
        a.powerOff()
    }

    fun next() { DebugLog.i("UI", "нажато ⏭"); actions?.next() }
    fun previous() { DebugLog.i("UI", "нажато ⏮"); actions?.previous() }

    fun setEq(enabled: Boolean, gains: List<Float>) {
        equalizer.update(enabled, gains)
        viewModelScope.launch { prefs.saveEq(equalizer.state.value) }
    }

    /** Held: the sound without the equalizer. */
    fun compareEq(on: Boolean) {
        DebugLog.i("Eq", if (on) "сравнение: звук без эквалайзера" else "сравнение закончено")
        equalizer.compare(on)
    }

    /** The song on the radio for the lyrics screen and where the listener is in it (null: unknown). */
    fun radioSong(): Pair<Song?, Long?> {
        val clock = recorder.songClock()
        val title = clock?.title?.let { app.smradio.decodeEntities(it) } ?: _ui.value.track
        return TrackName.parse(title) to clock?.positionMs
    }

    fun cancelArm() { DebugLog.i("UI", "нажато: отмена ожидания песни"); recorder.disarm() }
    fun stopBackground() { DebugLog.i("UI", "нажато: остановить фоновую запись"); recorder.stopBackground() }

    /** REC: start / stop saving the song that is playing. */
    fun toggleRecord() {
        DebugLog.i("UI", "нажата кнопка REC")
        val u = _ui.value
        val st = catalog.value.stations.find { it.id == u.stationId }
        val mode = settings.settings.value.recMode
        recorder.toggle(RecMeta(u.stationId, st?.name ?: u.stationName, st?.genres ?: emptyList(), mode == 1, mode == 2))
    }

    // Saved recordings play through the same media session as the radio: headset and car buttons, the notification
    // and the restore after process death work for them too.

    private val _recShuffle = MutableStateFlow(shuffleFlag.get())
    /** saved songs in a random order (the switch on the recordings screen, D-126) */
    val recShuffle: StateFlow<Boolean> = _recShuffle.asStateFlow()

    fun setRecShuffle(on: Boolean) {
        _recShuffle.value = on
        shuffleFlag.set(on)
        DebugLog.i("RecPlay", "перемешать записи: $on")
        actions?.shuffleRecordings(on, playingRecording = _recPlay.value.id != null)
    }

    fun playRecording(r: Recording, list: List<Recording>) {
        val a = actions ?: return
        DebugLog.i("RecPlay", "играть запись: ${r.fileName} · список ${list.size}" + if (_recShuffle.value) " · вперемешку" else "")
        a.playList(list.map { MediaIds.recording(it.id) }, MediaIds.recording(r.id), startMs = 0L, shuffle = _recShuffle.value)
    }

    /** files to play as soon as the player is there: the app was opened by them */
    private var waiting: List<Recording>? = null

    /** Files handed over by another app, one after another in their own order. */
    fun playOpened(files: List<Recording>) {
        val a = actions ?: run { waiting = files; return }
        val ids = files.map { MediaIds.recording(it.id) }
        DebugLog.i("Open", "играю свои файлы: ${files.size}, первый ${files.firstOrNull()?.fileName}")
        clearError()
        if (ids.isNotEmpty()) a.playList(ids, ids.first(), startMs = 0L)
    }

    /** The button of [PlayerUi.offer]. The switch "shuffle" of the recordings stays as it is: the order itself is random. */
    fun acceptOffer() {
        val a = actions ?: return
        when (_ui.value.offer) {
            OfflineOffer.Offer.RECORDINGS -> {
                val ids = OwnRecordings.order(OwnRecordings.good(recordings.items.value), station(_ui.value.stationId)).map { MediaIds.recording(it) }
                DebugLog.i("Offline", "нажато: включить записи, ${ids.size}")
                if (ids.isNotEmpty()) a.playList(ids, ids.first(), startMs = 0L)
            }
            OfflineOffer.Offer.RADIO -> viewModelScope.launch {
                val plan = prefs.lastStation.first()?.restore(stations.full.stations.map { it.id }.toSet())
                DebugLog.i("Offline", "нажато: к радио, ${plan?.let { it.ids[it.index] } ?: "станции больше нет"}")
                if (plan == null) stopRec() else a.playList(plan.ids, plan.ids[plan.index])
            }
            OfflineOffer.Offer.NONE -> {}
        }
    }

    private var clipJob: Job? = null

    /** A paragraph of the lyrics from a saved recording: plays [startMs]..[endMs] and pauses there. */
    fun playClip(recordingId: String, startMs: Long, endMs: Long) {
        val a = actions ?: return
        DebugLog.i("RecPlay", "абзац из записи $recordingId: ${startMs / 1000.0}–${endMs / 1000.0} с")
        a.playClip(MediaIds.recording(recordingId), startMs, endMs)
        clipJob?.cancel()
        clipJob = viewModelScope.launch {
            do { delay(CLIP_TICK_MS) } while (a.clipTick())
        }
    }

    /** Another sound of the app is heard now, see [PlaybackActions.hush]. */
    fun hush() {
        DebugLog.i("UI", "радио или запись замолкает на время" + if (recorder.state.value.recording) ", идёт REC — без паузы" else "")
        actions?.hush(recorder.state.value.recording)
    }

    fun unhush() { actions?.unhush() }

    fun toggleRecPlay() { actions?.toggleRecording() }
    fun seekRec(f: Float) { actions?.seekFraction(f) }
    fun nextRec() { actions?.next() }
    fun previousRec() { actions?.previous() }

    /** "✕ РАДИО": leave the recordings and put the last radio station back, paused. */
    fun stopRec() {
        val a = actions ?: return
        viewModelScope.launch {
            a.backToRadio(prefs.lastStation.first()?.restore(stations.full.stations.map { it.id }.toSet()))
        }
    }

    /** A recording that is playing is left before it is deleted. */
    fun leaveIfPlaying(r: Recording) {
        if (_recPlay.value.id == r.id) stopRec()
    }

    fun setRegion(id: String) {
        viewModelScope.launch { prefs.saveRegion(id) }
    }

    fun toggleFavorite(stationId: String) {
        viewModelScope.launch { prefs.toggleFavorite(stationId) }
    }

    override fun onCleared() {
        session.release()
        super.onCleared()
    }

    companion object {
        fun factory(container: AppContainer, context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                PlayerViewModel(
                    MediaSessionLink(context), container.network.catalog, container.prefs, container.recording.recorder, container.eq,
                    container.settingsRepository, container.recording.store, PrefsFlag(context, "playback", SHUFFLE_KEY),
                    container.visibility.visible,
                    housekeeping = { container.recording.store.prune(); container.recording.store.audit() },
                    words = { SearchWords.of(context) },
                    opened = container.recording.opened.items,
                )
            }
        }
    }
}

/** A yes/no in the app's private preferences. */
internal class PrefsFlag(context: Context, file: String, private val key: String) : PlayerViewModel.Flag {
    private val prefs = context.applicationContext.getSharedPreferences(file, Context.MODE_PRIVATE)
    override fun get(): Boolean = prefs.getBoolean(key, false)
    override fun set(on: Boolean) { prefs.edit { putBoolean(key, on) } }
}

/** how often a paragraph played from a recording checks whether it reached its end */
private const val CLIP_TICK_MS = 50L
/** how often the progress bar of a playing recording moves */
private const val PROGRESS_TICK_MS = 500L
private const val SHUFFLE_KEY = "rec_shuffle"
