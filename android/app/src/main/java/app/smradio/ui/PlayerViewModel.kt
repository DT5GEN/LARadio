package app.smradio.ui

import android.app.Application
import android.content.ComponentName
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import app.smradio.App
import app.smradio.debug.DebugLog
import app.smradio.data.Settings
import app.smradio.data.Station
import app.smradio.playback.LiveStats
import app.smradio.playback.MediaIds
import app.smradio.playback.PlaybackService
import app.smradio.playback.dsp.EqState
import app.smradio.playback.rec.RecMeta
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.Recording
import kotlinx.coroutines.Dispatchers
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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
    val info: String = "",
    /** seconds behind the live broadcast (paused or playing from the buffer); 0 = on air */
    val behindSec: Int = 0,
    /** the controls currently belong to a saved recording, not to the radio */
    val fromRecording: Boolean = false,
)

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
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var errorStationId: String? = null
    private var status = PlaybackService.STATUS_OK
    private var kbps = 0
    private var format = ""
    private var qualityTag = ""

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
                if (container.settings.state.value.healthScan && !container.health.running) startScan(false)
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
                kotlinx.coroutines.delay(500)
                if (_recPlay.value.playing) sync()
            }
        }
        viewModelScope.launch { LiveStats.behindSec.collect { sec -> _ui.update { it.copy(behindSec = sec) } } }
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).setListener(sessionListener).buildAsync()
        controllerFuture = future
        future.addListener({
            controller = future.get().also { it.addListener(playerListener) }
            sync()
            restoreLastStation()
        }, ContextCompat.getMainExecutor(app))
    }

    private fun sync() {
        val c = controller ?: return
        val md = c.mediaMetadata
        val station = md.artist?.toString() ?: md.title?.toString()
        val title = md.title?.toString()?.let { app.smradio.decodeEntities(it) }
        val id = c.currentMediaItem?.mediaId
        val recId = MediaIds.recordingId(id)
        _recPlay.value = if (recId == null) RecPlayState() else RecPlayState(
            id = recId,
            playing = c.isPlaying,
            posMs = c.currentPosition.coerceAtLeast(0).toInt(),
            durMs = c.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0)?.toInt() ?: 0,
            error = c.playerError?.let { "Файл не воспроизводится (${it.errorCodeName})" },
        )
        _ui.value = PlayerUi(
            stationId = id,
            stationName = station,
            track = title?.takeIf { it != station },
            isPlaying = c.isPlaying,
            buffering = c.playWhenReady && c.playbackState == Player.STATE_BUFFERING,
            failed = id != null && id == errorStationId,
            reconnecting = c.playWhenReady && status == PlaybackService.STATUS_RECONNECTING,
            offline = c.playWhenReady && status == PlaybackService.STATUS_OFFLINE,
            info = streamInfo(),
            behindSec = LiveStats.behindSec.value,
        )
    }

    private fun streamInfo(): String {
        val quality = when (qualityTag) {
            "high" -> "ВЫС"
            "medium" -> "СРЕД"
            "low" -> "ЭКОН"
            else -> ""
        }
        return listOfNotNull(
            kbps.takeIf { it > 0 }?.let { "${it}K" },
            format.takeIf { it.isNotEmpty() }?.uppercase(),
            quality.takeIf { it.isNotEmpty() },
        ).joinToString(" · ")
    }

    /**
     * After process death the player is empty: put the last station back, paused. Not prepared, so nothing is
     * downloaded until ▶ (togglePlay prepares an idle player).
     */
    private fun restoreLastStation() {
        val c = controller ?: return
        if (c.mediaItemCount > 0) return
        viewModelScope.launch {
            val last = container.prefs.lastPlayed.first() ?: return@launch
            val plan = last.restore(playableIds()) ?: return@launch
            if (c.mediaItemCount > 0) return@launch
            val isRec = MediaIds.isRecording(last.stationId)
            DebugLog.i("UI", "восстановлено после перезапуска: ${last.stationId} (на паузе${if (isRec) ", ${last.positionMs / 1000} с" else ""})")
            c.setMediaItems(
                plan.ids.map { MediaItem.Builder().setMediaId(it).build() }, plan.index,
                if (isRec && last.positionMs > 0) last.positionMs else C.TIME_UNSET,
            )
        }
    }

    private fun playableIds(): Set<String> =
        container.catalogRepo.full.stations.map { it.id }.toSet() + container.recordings.items.value.map { MediaIds.recording(it.id) }

    /** Play [station] inside [playlist] so that prev/next buttons switch stations within the list. */
    fun play(station: Station, playlist: List<Station>) {
        val c = controller ?: run { DebugLog.e("UI", "нажата станция «${station.name}», но плеер ещё не подключён"); return }
        val list = playlist.filter { it.playable }
        val index = list.indexOfFirst { it.id == station.id }
        DebugLog.i("UI", "НАЖАТА станция ${station.id} «${station.name}» · список ${list.size} · индекс $index · сейчас играет ${_ui.value.stationId}")
        if (index < 0) { DebugLog.e("UI", "станции нет в списке — команда не отправлена"); return }
        errorStationId = null
        c.setMediaItems(list.map { MediaItem.Builder().setMediaId(it.id).build() }, index, C.TIME_UNSET)
        c.prepare()
        c.play()
    }

    fun togglePlay() {
        val c = controller ?: return
        DebugLog.i("UI", "нажата кнопка ▶/⏸ (играет=${c.isPlaying}, playWhenReady=${c.playWhenReady}, состояние=${c.playbackState})")
        val u = _ui.value
        if (u.reconnecting || u.offline) {
            c.pause() // cancel the automatic reconnection
        } else if (c.playbackState == Player.STATE_IDLE && c.currentMediaItem != null) {
            errorStationId = null
            c.prepare(); c.play()
        } else if (c.playWhenReady) c.pause() else c.play()
    }

    /** Hold on ▶/⏸: reconnect and continue from the live broadcast instead of the buffered past. */
    fun goLive() {
        val c = controller ?: return
        if (c.currentMediaItem == null) return
        DebugLog.i("UI", "удержание ▶: в прямой эфир (отставание ${_ui.value.behindSec} с)")
        errorStationId = null
        c.sendCustomCommand(SessionCommand(PlaybackService.CMD_GO_LIVE, Bundle.EMPTY), Bundle.EMPTY)
    }

    fun next() { DebugLog.i("UI", "нажато ⏭"); controller?.seekToNextMediaItem() }
    fun previous() { DebugLog.i("UI", "нажато ⏮"); controller?.seekToPreviousMediaItem() }

    fun setEq(enabled: Boolean, gains: List<Float>) {
        container.eq.update(enabled, gains)
        viewModelScope.launch { container.prefs.saveEq(container.eq.state.value) }
    }

    private fun updateSettings(block: (Settings) -> Settings) = container.settingsRepository.update(block)

    /** REC: start / stop saving the song that is playing. */
    fun cancelArm() { DebugLog.i("UI", "нажато: отмена ожидания песни"); container.recorder.disarm() }

    fun toggleRecord() {
        DebugLog.i("UI", "нажата кнопка REC")
        val u = _ui.value
        val st = catalog.value.stations.find { it.id == u.stationId }
        container.recorder.toggle(RecMeta(u.stationId, st?.name ?: u.stationName, st?.genres ?: emptyList(), container.settings.state.value.recMode == 1, container.settings.state.value.recMode == 2))
    }

    // Saved recordings play through the same media session as the radio: headset and car buttons, the notification
    // and the restore after process death work for them too.

    fun playRecording(r: Recording, list: List<Recording>) {
        val c = controller ?: return
        val index = list.indexOfFirst { it.id == r.id }.coerceAtLeast(0)
        DebugLog.i("RecPlay", "играть запись: ${r.fileName} · список ${list.size}")
        c.setMediaItems(list.map { MediaItem.Builder().setMediaId(MediaIds.recording(it.id)).build() }, index, 0L)
        c.prepare()
        c.play()
    }

    fun toggleRecPlay() {
        val c = controller ?: return
        when {
            c.playbackState == Player.STATE_IDLE && c.currentMediaItem != null -> { c.prepare(); c.play() }
            c.playbackState == Player.STATE_ENDED -> { c.seekToDefaultPosition(); c.play() }
            c.playWhenReady -> c.pause()
            else -> c.play()
        }
    }

    fun seekRec(f: Float) {
        val c = controller ?: return
        val d = c.duration
        if (d != C.TIME_UNSET && d > 0) c.seekTo((d * f.coerceIn(0f, 1f)).toLong())
    }

    fun nextRec() { controller?.seekToNextMediaItem() }
    fun previousRec() { controller?.seekToPreviousMediaItem() }

    /** "✕ РАДИО": leave the recordings and put the last radio station back, paused. */
    fun stopRec() {
        val c = controller ?: return
        c.pause()
        viewModelScope.launch {
            val plan = container.prefs.lastStation.first()?.restore(container.catalogRepo.full.stations.map { it.id }.toSet())
            if (plan == null) {
                c.clearMediaItems()
            } else {
                c.setMediaItems(plan.ids.map { MediaItem.Builder().setMediaId(it).build() }, plan.index, C.TIME_UNSET)
            }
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
