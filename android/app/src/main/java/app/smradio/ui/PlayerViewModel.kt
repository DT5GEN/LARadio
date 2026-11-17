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
import androidx.media3.session.SessionToken
import app.smradio.App
import app.smradio.data.BufferProfile
import app.smradio.data.QualitySetting
import app.smradio.data.Settings
import app.smradio.data.Station
import app.smradio.playback.LiveStats
import app.smradio.playback.PlaybackService
import app.smradio.playback.dsp.EqState
import app.smradio.playback.rec.RecMeta
import app.smradio.playback.rec.Recording
import app.smradio.schedule.RecPlan
import kotlinx.coroutines.Dispatchers
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** State of "update the stations of this country". */
data class CountrySyncState(val busy: Boolean = false, val error: String? = null)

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
)

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as App).container

    val catalog = container.catalogRepo.catalog
    val favorites = container.prefs.favorites
    val region = container.prefs.region
    val selectedRegions = container.prefs.selectedRegions
    val syncInfo: StateFlow<Map<String, Pair<Long, Int>>> = container.catalogRepo.syncInfo
    private val _syncState = MutableStateFlow<Map<String, CountrySyncState>>(emptyMap())
    val syncState: StateFlow<Map<String, CountrySyncState>> = _syncState.asStateFlow()
    private var selection: List<String> = listOf("la", "es", "se")
    val rec = container.recorder.state
    val recordings: StateFlow<List<Recording>> = container.recordings.items
    val recPlay = container.recPlayer.state
    val plans: StateFlow<List<RecPlan>> = container.schedule.items
    val eq: StateFlow<EqState> = container.eq.state
    val settings: StateFlow<Settings> = container.settings.state
    val sleepEnd: StateFlow<Long?> = container.sleep.endAtMs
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

    init {
        viewModelScope.launch { container.prefs.selectedRegions.collect { selection = it } }
        viewModelScope.launch {
            container.catalogRepo.refresh()
            autoSync()
        }
        viewModelScope.launch(Dispatchers.IO) { container.recordings.prune() }
        container.recPlayer.onStarted = { controller?.pause() }
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).setListener(sessionListener).buildAsync()
        controllerFuture = future
        future.addListener({
            controller = future.get().also { it.addListener(playerListener) }
            sync()
        }, ContextCompat.getMainExecutor(app))
    }

    private fun sync() {
        val c = controller ?: return
        val md = c.mediaMetadata
        val station = md.artist?.toString() ?: md.title?.toString()
        val title = md.title?.toString()
        val id = c.currentMediaItem?.mediaId
        if (c.isPlaying) container.recPlayer.stop() // the radio won: stop playing a saved song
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

    /** Play [station] inside [playlist] so that prev/next buttons switch stations within the list. */
    fun play(station: Station, playlist: List<Station>) {
        val c = controller ?: return
        val list = playlist.filter { it.playable }
        val index = list.indexOfFirst { it.id == station.id }
        if (index < 0) return
        errorStationId = null
        c.setMediaItems(list.map { MediaItem.Builder().setMediaId(it.id).build() }, index, C.TIME_UNSET)
        c.prepare()
        c.play()
    }

    fun togglePlay() {
        val c = controller ?: return
        val u = _ui.value
        if (u.reconnecting || u.offline) {
            c.pause() // cancel the automatic reconnection
        } else if (c.playbackState == Player.STATE_IDLE && c.currentMediaItem != null) {
            errorStationId = null
            c.prepare(); c.play()
        } else if (c.playWhenReady) c.pause() else c.play()
    }

    fun next() { controller?.seekToNextMediaItem() }
    fun previous() { controller?.seekToPreviousMediaItem() }

    fun setEq(enabled: Boolean, gains: List<Float>) {
        container.eq.update(enabled, gains)
        viewModelScope.launch { container.prefs.saveEq(container.eq.state.value) }
    }

    fun setQuality(quality: QualitySetting) = updateSettings { it.copy(quality = quality) }

    fun setBuffer(buffer: BufferProfile) = updateSettings { it.copy(buffer = buffer) }

    fun setCrt(level: Int) = updateSettings { it.copy(crt = level) }

    fun setRecMode(mode: Int) = updateSettings { it.copy(recMode = mode) }

    private fun updateSettings(block: (Settings) -> Settings) {
        container.settings.update(block)
        viewModelScope.launch { container.prefs.saveSettings(container.settings.state.value) }
    }

    /** minutes = 0 turns the sleep timer off. */
    fun setSleepTimer(minutes: Int) {
        if (minutes <= 0) container.sleep.cancel() else container.sleep.start(minutes)
    }

    /** REC: start / stop saving the song that is playing. */
    fun toggleRecord() {
        val u = _ui.value
        val st = catalog.value.stations.find { it.id == u.stationId }
        container.recorder.toggle(RecMeta(u.stationId, st?.name ?: u.stationName, st?.genres ?: emptyList(), container.settings.state.value.recMode == 1))
    }

    fun playRecording(r: Recording, list: List<Recording>) = container.recPlayer.play(r, list)
    fun toggleRecPlay() = container.recPlayer.toggle()
    fun seekRec(f: Float) = container.recPlayer.seekFraction(f)
    fun nextRec() = container.recPlayer.next()
    fun previousRec() = container.recPlayer.previous()
    fun stopRec() = container.recPlayer.stop()
    fun addPlan(plan: RecPlan) = container.schedule.add(plan)
    fun deletePlan(plan: RecPlan) = container.schedule.remove(plan.id)
    fun togglePlan(plan: RecPlan) = container.schedule.setEnabled(plan.id, !plan.enabled)
    fun deleteRecording(r: Recording) {
        if (container.recPlayer.state.value.id == r.id) container.recPlayer.stop()
        viewModelScope.launch(Dispatchers.IO) { container.recordings.remove(r.id) }
    }

    /** Once a day (at app start) refresh the stations of the chosen countries. */
    private suspend fun autoSync() {
        val now = System.currentTimeMillis()
        for (id in container.prefs.selectedRegions.first().filter { it != "la" }) {
            val at = container.catalogRepo.syncInfo.value[id]?.first
            if (at == null || now - at > 24 * 3_600_000L) doSync(id)
        }
    }

    private suspend fun doSync(id: String) {
        if (id == "la" || _syncState.value[id]?.busy == true) return
        _syncState.value = _syncState.value + (id to CountrySyncState(busy = true))
        try {
            container.catalogRepo.syncCountry(id)
            _syncState.value = _syncState.value + (id to CountrySyncState())
        } catch (e: Exception) {
            _syncState.value = _syncState.value + (id to CountrySyncState(error = e.message ?: "ошибка"))
        }
    }

    fun syncCountry(id: String) { viewModelScope.launch { doSync(id) } }

    fun syncAllCountries() { viewModelScope.launch { selection.forEach { doSync(it) } } }

    /** Tick / untick a country (at most 3, at least 1). A newly ticked country is downloaded right away. */
    fun toggleCountry(id: String) {
        val cur = selection
        val next = when {
            id in cur -> if (cur.size > 1) cur - id else return
            cur.size >= 3 -> return
            else -> cur + id
        }
        selection = next
        viewModelScope.launch {
            container.prefs.saveSelectedRegions(next)
            if (id !in cur) {
                container.prefs.saveRegion(id)
                doSync(id)
            }
        }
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
