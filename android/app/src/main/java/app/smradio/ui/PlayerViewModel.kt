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
import app.smradio.data.BufferProfile
import app.smradio.data.QualitySetting
import app.smradio.data.Settings
import app.smradio.data.Station
import app.smradio.playback.LiveStats
import app.smradio.playback.MediaIds
import app.smradio.playback.PlaybackService
import app.smradio.playback.dsp.EqState
import app.smradio.playback.rec.RecMeta
import app.smradio.playback.rec.RecPlayState
import app.smradio.playback.rec.Recording
import app.smradio.schedule.RecPlan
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
    val syncInfo: StateFlow<Map<String, Pair<Long, Int>>> = container.catalogRepo.syncInfo
    private val _syncState = MutableStateFlow<Map<String, CountrySyncState>>(emptyMap())
    val syncState: StateFlow<Map<String, CountrySyncState>> = _syncState.asStateFlow()
    private var selection: List<String> = listOf("la", "es", "se")
    val rec = container.recorder.state
    val recordings: StateFlow<List<Recording>> = container.recordings.items
    /** a saved recording playing in the session (id "rec:…"), shown in the bottom panel instead of the radio */
    private val _recPlay = MutableStateFlow(RecPlayState())
    val recPlay: StateFlow<RecPlayState> = _recPlay.asStateFlow()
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

    // hidden routing screen (stations blocked by the provider go through the user's own proxy)
    val proxyConfig = container.proxy.config
    private val _proxyTests = MutableStateFlow<Map<Int, String>>(emptyMap())
    val proxyTests: StateFlow<Map<Int, String>> = _proxyTests.asStateFlow()
    fun proxyMode(m: Int) = container.proxy.setMode(m)
    fun setCountryLock(id: String, on: Boolean) = container.proxy.setLocked(id, on)
    /** text may hold one link or many (a whole export / subscription); returns the report shown on the screen */
    fun proxyImport(name: String, text: String): String = container.proxy.importText(text, name).text()
    fun proxyTestAll() { container.proxy.config.value.profiles.indices.forEach { proxyTest(it) } }
    fun proxyRemove(i: Int) { container.proxy.remove(i); _proxyTests.value = emptyMap() }
    fun proxyTest(i: Int) {
        _proxyTests.update { it + (i to "проверяю…") }
        viewModelScope.launch(Dispatchers.IO) {
            val r = container.proxy.test(i)
            DebugLog.i("Route", "проверка прокси ${i + 1}: $r")
            _proxyTests.update { it + (i to r) }
        }
    }

    fun setDebug(on: Boolean) { DebugLog.i("UI", "режим отладки: $on"); updateSettings { it.copy(debug = on) } }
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
            autoSync()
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

    fun setQuality(quality: QualitySetting) = updateSettings { it.copy(quality = quality) }

    fun setBuffer(buffer: BufferProfile) = updateSettings { it.copy(buffer = buffer) }

    fun setCrt(level: Int) = updateSettings { it.copy(crt = level) }

    fun setRecMode(mode: Int) = updateSettings { it.copy(recMode = mode) }

    private fun updateSettings(block: (Settings) -> Settings) {
        container.settings.update(block)
        DebugLog.i("Settings", container.settings.state.value.toString())
        viewModelScope.launch { container.prefs.saveSettings(container.settings.state.value) }
    }

    /** minutes = 0 turns the sleep timer off. */
    fun setSleepTimer(minutes: Int) {
        if (minutes <= 0) container.sleep.cancel() else container.sleep.start(minutes)
    }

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
    fun addPlan(plan: RecPlan) = container.schedule.add(plan)
    fun deletePlan(plan: RecPlan) = container.schedule.remove(plan.id)
    fun togglePlan(plan: RecPlan) = container.schedule.setEnabled(plan.id, !plan.enabled)
    fun deleteRecording(r: Recording) {
        if (_recPlay.value.id == r.id) stopRec()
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
        DebugLog.i("Sync", "синхронизация страны $id…")
        try {
            val r = container.catalogRepo.syncCountry(id)
            DebugLog.i("Sync", "страна $id: получено станций ${r.stations.size}")
            _syncState.value = _syncState.value + (id to CountrySyncState())
        } catch (e: Exception) {
            DebugLog.e("Sync", "страна $id не обновлена: ${e.message}")
            _syncState.value = _syncState.value + (id to CountrySyncState(error = e.message ?: "ошибка"))
        }
    }

    private val _userMsg = MutableStateFlow<Pair<String, Boolean>?>(null) // text, isError
    val userMsg: StateFlow<Pair<String, Boolean>?> = _userMsg.asStateFlow()
    private val _userBusy = MutableStateFlow(false)
    val userBusy: StateFlow<Boolean> = _userBusy.asStateFlow()

    fun clearUserMsg() { _userMsg.value = null }

    /** A country that received new stations becomes a tab if there is room (max 3). */
    private suspend fun ensureSelected(code: String): String {
        val id = code.lowercase()
        if (id in selection) return ""
        if (selection.size >= 3) return " Страна не выбрана: уберите одну из трёх, чтобы увидеть её вкладку."
        val next = selection + id
        selection = next
        container.prefs.saveSelectedRegions(next)
        container.prefs.saveRegion(id)
        return " Страна добавлена во вкладки."
    }

    /** Manual form: checks that the stream really plays, then saves the station. */
    fun addManualStation(code: String, name: String, address: String, genre: String, freq: String) {
        if (_userBusy.value) return
        viewModelScope.launch {
            _userBusy.value = true
            _userMsg.value = "Проверяю доступ к станции…" to false
            try {
                if (name.isBlank()) throw java.io.IOException("введите название")
                val ok = container.catalogRepo.checker.check(address)
                val st = app.smradio.data.userStation(code, name.trim(), ok.url, genre, ok.format, freq, ok.bitrate)
                val n = container.catalogRepo.addUserStations(listOf(st))
                _userMsg.value = if (n == 0) "Такая станция уже есть." to true
                else ("Станция «${name.trim()}» добавлена." + ensureSelected(code)) to false
            } catch (e: Exception) {
                DebugLog.e("User", "станция не добавлена: ${e.message}")
                _userMsg.value = "Не добавлено: ${e.message ?: "ошибка"}" to true
            } finally {
                _userBusy.value = false
            }
        }
    }

    /** File import (Radio Browser json / m3u / pls / xspf) into the chosen country. */
    fun importStationsFile(code: String, uri: android.net.Uri) {
        if (_userBusy.value) return
        viewModelScope.launch {
            _userBusy.value = true
            _userMsg.value = "Читаю файл…" to false
            try {
                val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                } ?: throw java.io.IOException("не удалось открыть файл")
                val n = container.catalogRepo.importText(code, text)
                _userMsg.value = (if (n == 0) "Все станции из файла уже были добавлены." else "Импортировано станций: $n. Рабочий ли поток, проверяется при запуске.") +
                    ensureSelected(code) to false
            } catch (e: Exception) {
                DebugLog.e("User", "импорт не удался: ${e.message}")
                _userMsg.value = "Импорт не удался: ${e.message ?: "ошибка"}" to true
            } finally {
                _userBusy.value = false
            }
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
        DebugLog.i("UI", "страны: ${cur.joinToString()} → ${next.joinToString()}")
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
