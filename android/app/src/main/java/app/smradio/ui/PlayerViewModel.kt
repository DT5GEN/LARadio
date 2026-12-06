package app.smradio.ui

import androidx.core.content.edit
import android.app.Application
import android.content.ComponentName
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.smradio.App
import app.smradio.R
import app.smradio.data.Settings
import app.smradio.data.Station
import app.smradio.debug.DebugLog
import app.smradio.playback.LiveStats
import app.smradio.playback.MediaIds
import app.smradio.playback.PlaybackService
import app.smradio.playback.dsp.EqState
import app.smradio.playback.rec.RecMeta
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.Recording
import app.smradio.text.UiText
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import app.smradio.BackgroundPolicy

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
)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as App).container

    val catalog = container.catalogRepo.catalog
    val favorites = container.prefs.favorites
    val region = container.prefs.region
    val selectedRegions = container.prefs.selectedRegions
    private var selection: List<String> = listOf("la", "es", "se")
    val rec = container.recorder.state
    /** a saved recording playing in the session (id "rec:…"), shown in the bottom panel instead of the radio */
    private val _recPlay = MutableStateFlow(RecPlayState())
    val recPlay: StateFlow<RecPlayState> = _recPlay.asStateFlow()
    val eq: StateFlow<EqState> = container.eq.state
    val bufferedSec: StateFlow<Int> = LiveStats.bufferedSec

    private val _ui = MutableStateFlow(PlayerUi())
    val ui: StateFlow<PlayerUi> = _ui.asStateFlow()

    private var controller: MediaController? = null
    /** play controls as commands (unit-tested); null until the session is connected */
    private var actions: PlaybackActions? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var errorStationId: String? = null
    private var status = PlaybackService.STATUS_OK
    private var kbps = 0
    private var format = ""
    private var qualityTag = ""
    private var liveTrack: String? = null

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = sync()
    }

    private val sessionListener = object : MediaController.Listener {
        override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
            errorStationId = extras.getString(PlaybackService.EXTRA_ERROR_STATION)
            status = extras.getString(PlaybackService.EXTRA_STATUS) ?: PlaybackService.STATUS_OK
            kbps = extras.getInt(PlaybackService.EXTRA_KBPS, 0)
            format = extras.getString(PlaybackService.EXTRA_FORMAT) ?: ""
            qualityTag = extras.getString(PlaybackService.EXTRA_QUALITY) ?: ""
            liveTrack = extras.getString(PlaybackService.EXTRA_TRACK)
            sync()
        }
    }

    /** background availability check */
    val scan = container.health.state

    private fun startScan(force: Boolean) {
        if (container.settings.state.value.healthScan || force) container.health.start(selection.toSet(), force)
    }

    fun scanNow() { DebugLog.i("UI", "нажато: проверить станции сейчас"); container.health.start(selection.toSet(), true) }
    fun stopScan() = container.health.stop()

    fun shareLog(minutes: Int) {
        DebugLog.i("UI", "нажато: отправить журнал ($minutes мин)")
        try {
            DebugLog.share(getApplication(), minutes, container.debugHeader())
        } catch (e: Exception) {
            DebugLog.e("Debug", "не удалось открыть отправку журнала", e)
        }
    }


    fun setHealthScan(on: Boolean) {
        DebugLog.i("UI", "фоновая проверка станций: $on")
        updateSettings { it.copy(healthScan = on) }
        if (on) startScan(false) else container.health.stop()
    }
    fun setHideDead(on: Boolean) {
        DebugLog.i("UI", "скрывать недоступные: $on")
        container.catalogRepo.hideDead = on
        updateSettings { it.copy(hideDead = on) }
    }

    init {
        viewModelScope.launch {
            container.settings.state.map { it.hideDead }.distinctUntilChanged().collect { container.catalogRepo.hideDead = it }
        }
        viewModelScope.launch {
            // first pass shortly after start, then every 15 minutes: only stations not checked in the last 12 hours
            kotlinx.coroutines.delay(20_000)
            while (true) {
                // only while the app is on screen: in the background it is CPU the system punishes (BackgroundPolicy)
                if (container.settings.state.value.healthScan && !container.health.running && BackgroundPolicy.healthScan(container.visibility.visible.value)) startScan(false)
                kotlinx.coroutines.delay(15 * 60_000L)
            }
        }
        viewModelScope.launch { container.prefs.selectedRegions.collect { selection = it } }
        viewModelScope.launch {
            container.catalogRepo.refresh()
        }
        viewModelScope.launch(Dispatchers.IO) { container.recordings.prune(); container.recordings.audit() }
        viewModelScope.launch {
            // position of a playing recording for the progress bar
            while (true) {
                container.visibility.visible.awaitOnScreen() // nobody sees the progress bar in the background (D-131)
                kotlinx.coroutines.delay(500)
                if (_recPlay.value.playing) sync()
            }
        }
        viewModelScope.launch { LiveStats.behindSec.collect { sec -> _ui.update { it.copy(behindSec = sec) } } }
        viewModelScope.launch { LiveStats.missedSec.collect { sec -> _ui.update { it.copy(missedSec = sec) } } }
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).setListener(sessionListener).buildAsync()
        controllerFuture = future
        future.addListener({
            controller = future.get().also { it.addListener(playerListener); actions = PlaybackActions(ControllerPlayer(it)) }
            sync()
            restoreLastStation()
        }, ContextCompat.getMainExecutor(app))
    }

    private fun sync() {
        val c = controller ?: return
        val md = c.mediaMetadata
        val id = c.currentMediaItem?.mediaId
        val recId = MediaIds.recordingId(id)
        // the session's metadata carries the song for the notification (D-144); the station's own name is in its item
        val station = if (recId == null) c.currentMediaItem?.mediaMetadata?.title?.toString() ?: md.title?.toString()
            else md.artist?.toString() ?: md.title?.toString()
        val title = md.title?.toString()?.let { app.smradio.decodeEntities(it) }
        _recPlay.value = if (recId == null) RecPlayState() else RecPlayState(
            id = recId,
            playing = c.isPlaying,
            posMs = c.currentPosition.coerceAtLeast(0).toInt(),
            durMs = c.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0)?.toInt() ?: 0,
            error = c.playerError?.let { UiText.res(R.string.rec_play_error, it.errorCodeName) },
        )
        _ui.value = PlayerUi(
            stationId = id,
            stationName = station,
            // the radio: the song from the stream metadata; a saved recording: its own title
            track = if (recId == null) liveTrack?.takeIf { it != station } else title?.takeIf { it != station },
            isPlaying = c.isPlaying,
            buffering = c.playWhenReady && c.playbackState == Player.STATE_BUFFERING,
            failed = id != null && id == errorStationId,
            reconnecting = c.playWhenReady && status == PlaybackService.STATUS_RECONNECTING,
            offline = c.playWhenReady && status == PlaybackService.STATUS_OFFLINE,
            info = streamInfo(),
            behindSec = LiveStats.behindSec.value,
            missedSec = LiveStats.missedSec.value,
            off = recId == null && actions?.isOff() == true,
        )
    }

    private fun streamInfo(): UiText {
        val quality = when (qualityTag) {
            "high" -> UiText.res(R.string.quality_high_short)
            "medium" -> UiText.res(R.string.quality_medium_short)
            "low" -> UiText.res(R.string.quality_low_short)
            else -> null
        }
        return UiText.Join(
            listOfNotNull(
                kbps.takeIf { it > 0 }?.let { UiText.Raw("${it}K") },
                format.takeIf { it.isNotEmpty() }?.let { UiText.Raw(it.uppercase()) },
                quality,
            ),
            " · ",
        )
    }

    /**
     * After process death the player is empty: put the last station back, paused. Not prepared, so nothing is
     * downloaded until ▶ (togglePlay prepares an idle player).
     */
    private fun restoreLastStation() {
        val a = actions ?: return
        viewModelScope.launch {
            val last = container.prefs.lastPlayed.first() ?: return@launch
            val plan = last.restore(playableIds()) ?: return@launch
            val isRec = MediaIds.isRecording(last.stationId)
            DebugLog.i("UI", "восстановлено после перезапуска: ${last.stationId} (на паузе${if (isRec) ", ${last.positionMs / 1000} с" else ""})")
            a.putBack(plan, if (isRec && last.positionMs > 0) last.positionMs else null)
        }
    }

    private fun playableIds(): Set<String> =
        container.catalogRepo.full.stations.map { it.id }.toSet() + container.recordings.items.value.map { MediaIds.recording(it.id) }

    /** Play [station] inside [playlist] so that prev/next buttons switch stations within the list. */
    fun play(station: Station, playlist: List<Station>) {
        val a = actions ?: run { DebugLog.e("UI", "нажата станция «${station.name}», но плеер ещё не подключён"); return }
        val ids = playlist.filter { it.playable }.map { it.id }
        DebugLog.i("UI", "НАЖАТА станция ${station.id} «${station.name}» · список ${ids.size} · индекс ${ids.indexOf(station.id)} · сейчас играет ${_ui.value.stationId}")
        errorStationId = null
        if (!a.playList(ids, station.id)) DebugLog.e("UI", "станции нет в списке — команда не отправлена")
    }

    /** "Play Power 106" from the voice assistant: the best match, inside its genre so ⏮ ⏭ keep working. */
    fun playFromSearch(query: String) {
        val stations = container.catalogRepo.full.stations
        val station = app.smradio.playback.StationSearch.best(query, stations)
        DebugLog.i("UI", "голосовой запрос «$query» → ${station?.let { "${it.id} «${it.name}»" } ?: "ничего не найдено"}")
        if (station == null) {
            if (query.isBlank() && !_ui.value.isPlaying) togglePlay()
            return
        }
        val genre = station.genres.firstOrNull()
        play(station, stations.filter { it.playable && (genre == null || genre in it.genres) && it.region == station.region })
    }

    fun togglePlay() {
        val a = actions ?: return
        val u = _ui.value
        DebugLog.i("UI", "нажата кнопка ▶/⏸ (играет=${u.isPlaying}, переподключение=${u.reconnecting}, нет сети=${u.offline})")
        errorStationId = null
        a.toggleRadio(u.reconnecting, u.offline)
    }

    /** Hold on ▶/⏸: reconnect and continue from the live broadcast instead of the buffered past. */
    fun goLive() {
        val a = actions ?: return
        DebugLog.i("UI", "удержание ▶: в прямой эфир (отставание ${_ui.value.behindSec} с)")
        errorStationId = null
        a.goLive()
    }

    /** Play held long: the radio is switched off; a song being recorded is saved first. */
    fun powerOff() {
        val a = actions ?: return
        DebugLog.i("UI", "долгое удержание ▶: радио выключено")
        if (container.recorder.state.value.recording) container.recorder.toggle(null)
        errorStationId = null
        a.powerOff()
    }

    fun next() { DebugLog.i("UI", "нажато ⏭"); actions?.next() }
    fun previous() { DebugLog.i("UI", "нажато ⏮"); actions?.previous() }

    fun setEq(enabled: Boolean, gains: List<Float>) {
        container.eq.update(enabled, gains)
        viewModelScope.launch { container.prefs.saveEq(container.eq.state.value) }
    }

    private fun updateSettings(block: (Settings) -> Settings) = container.settingsRepository.update(block)

    /** REC: start / stop saving the song that is playing. */
    /** The song on the radio for the lyrics screen and where the listener is in it (null: unknown). */
    fun radioSong(): Pair<app.smradio.lyrics.Song?, Long?> {
        val clock = container.recorder.songClock()
        val title = clock?.title?.let { app.smradio.decodeEntities(it) } ?: _ui.value.track
        return app.smradio.lyrics.TrackName.parse(title) to clock?.positionMs
    }

    fun cancelArm() { DebugLog.i("UI", "нажато: отмена ожидания песни"); container.recorder.disarm() }
    fun stopBackground() { DebugLog.i("UI", "нажато: остановить фоновую запись"); container.recorder.stopBackground() }

    fun toggleRecord() {
        DebugLog.i("UI", "нажата кнопка REC")
        val u = _ui.value
        val st = catalog.value.stations.find { it.id == u.stationId }
        container.recorder.toggle(RecMeta(u.stationId, st?.name ?: u.stationName, st?.genres ?: emptyList(), container.settings.state.value.recMode == 1, container.settings.state.value.recMode == 2))
    }

    // Saved recordings play through the same media session as the radio: headset and car buttons, the notification
    // and the restore after process death work for them too.

    private val playbackPrefs = app.getSharedPreferences("playback", android.content.Context.MODE_PRIVATE)
    private val _recShuffle = MutableStateFlow(playbackPrefs.getBoolean(SHUFFLE_KEY, false))
    /** saved songs in a random order (the switch on the recordings screen, D-126) */
    val recShuffle: StateFlow<Boolean> = _recShuffle.asStateFlow()

    fun setRecShuffle(on: Boolean) {
        _recShuffle.value = on
        playbackPrefs.edit { putBoolean(SHUFFLE_KEY, on) }
        DebugLog.i("RecPlay", "перемешать записи: $on")
        actions?.shuffleRecordings(on, playingRecording = _recPlay.value.id != null)
    }

    fun playRecording(r: Recording, list: List<Recording>) {
        val a = actions ?: return
        DebugLog.i("RecPlay", "играть запись: ${r.fileName} · список ${list.size}" + if (_recShuffle.value) " · вперемешку" else "")
        a.playList(list.map { MediaIds.recording(it.id) }, MediaIds.recording(r.id), startMs = 0L, shuffle = _recShuffle.value)
    }

    private var clipJob: kotlinx.coroutines.Job? = null

    /** A paragraph of the lyrics from a saved recording: plays [startMs]..[endMs] and pauses there. */
    fun playClip(recordingId: String, startMs: Long, endMs: Long) {
        val a = actions ?: return
        DebugLog.i("RecPlay", "абзац из записи $recordingId: ${startMs / 1000.0}–${endMs / 1000.0} с")
        a.playClip(MediaIds.recording(recordingId), startMs, endMs)
        clipJob?.cancel()
        clipJob = viewModelScope.launch {
            do { kotlinx.coroutines.delay(CLIP_TICK_MS) } while (a.clipTick())
        }
    }

    fun toggleRecPlay() {
        actions?.toggleRecording()
    }

    fun seekRec(f: Float) {
        actions?.seekFraction(f)
    }

    fun nextRec() { actions?.next() }
    fun previousRec() { actions?.previous() }

    /** "✕ РАДИО": leave the recordings and put the last radio station back, paused. */
    fun stopRec() {
        val a = actions ?: return
        viewModelScope.launch {
            a.backToRadio(container.prefs.lastStation.first()?.restore(container.catalogRepo.full.stations.map { it.id }.toSet()))
        }
    }
    /** A recording that is playing is left before it is deleted. */
    fun leaveIfPlaying(r: Recording) {
        if (_recPlay.value.id == r.id) stopRec()
    }



    fun setRegion(id: String) {
        viewModelScope.launch { container.prefs.saveRegion(id) }
    }

    fun toggleFavorite(stationId: String) {
        viewModelScope.launch { container.prefs.toggleFavorite(stationId) }
    }

    override fun onCleared() {
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }
}

/** how often a paragraph played from a recording checks whether it reached its end */
private const val CLIP_TICK_MS = 50L
private const val SHUFFLE_KEY = "rec_shuffle"
