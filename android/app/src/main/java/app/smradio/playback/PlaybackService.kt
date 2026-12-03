package app.smradio.playback

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import app.smradio.App
import app.smradio.R
import app.smradio.AppContainer
import app.smradio.data.BufferProfile
import app.smradio.data.QualitySetting
import app.smradio.data.Settings
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.debug.DebugLog
import app.smradio.playback.dsp.EqAudioProcessor
import app.smradio.playback.dsp.FftTapProcessor
import app.smradio.playback.dsp.SpectrumBus
import app.smradio.playback.rec.IcyMetadata
import app.smradio.playback.rec.IcyTeeDataSource
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import app.smradio.BackgroundPolicy

/**
 * Background radio playback + media session (notification, lock screen, Bluetooth/steering-wheel
 * buttons, Android Auto browse tree: Genres -> Stations).
 *
 * Recovery decisions (fallback streams, retry rounds, stall watchdog, quality step-down) live in [RecoveryPolicy];
 * this service reports player events to it and executes the returned [RecoveryAction]s.
 * The buffer profile (start delay, retry count, stall timeout) comes from user settings.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null
    private lateinit var player: ExoPlayer
    private lateinit var container: AppContainer
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var builtBuffer = BufferProfile.NORMAL
    /** a new buffer profile waits for a pause or a station change, see [ProfileChange] */
    private var pendingProfile = false
    private val liveDelay = LiveDelay()
    private var lastState = Player.STATE_IDLE
    private var appliedQuality = QualitySetting.AUTO
    private var netCallback: ConnectivityManager.NetworkCallback? = null

    private val recovery = RecoveryPolicy(
        startTimeoutMs = START_TIMEOUT_MS + BufferProfile.NORMAL.startMs,
        stallRestartMs = BufferProfile.NORMAL.stallRestartMs,
    )

    // per-station playback state (reset by resetStationState)
    private var currentId: String? = null
    private var errorStationId: String? = null
    private var pushedStatus = STATUS_OK
    private var infoKbps = 0
    private var infoFmt = ""
    private var infoQuality = ""
    /** the song heard now (stream metadata), pushed to the screens */
    private var liveTrack: String? = null

    private fun stateName(s: Int) = when (s) {
        Player.STATE_IDLE -> "IDLE"
        Player.STATE_BUFFERING -> "BUFFERING"
        Player.STATE_READY -> "READY"
        Player.STATE_ENDED -> "ENDED"
        else -> "?$s"
    }

    private fun nameOf(id: String?): String = id?.let { findStation(it)?.name?.let { n -> "$id «$n»" } ?: id } ?: "—"

    private var setToken = 0
    /** play was requested before the latest change (Android reports a focus loss also to an already paused player) */
    private var lastPlayWhenReady = false
    private var lastStat = 0L
    private var lastPositionSave = 0L
    private var lastBw = 0L

    private val settings: Settings get() = container.settings.state.value
    private val repo get() = container.catalogRepo

    private val startTimeout = Runnable {
        if (player.playWhenReady && player.playbackState != Player.STATE_READY) {
            DebugLog.w("Player", "таймаут запуска потока: ${nameOf(currentId)} (состояние ${stateName(player.playbackState)})")
        }
        execute(recovery.onStartTimeout(player.playWhenReady, player.playbackState == Player.STATE_READY, streamCount(), isOnline()))
    }

    private val stallRestart = Runnable {
        if (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING) {
            DebugLog.w("Player", "поток завис в буферизации — переподключаю ${nameOf(currentId)}")
        }
        execute(recovery.onStallTimeout(player.playWhenReady, player.playbackState == Player.STATE_BUFFERING, isOnline()))
    }

    private val retryRunnable = Runnable {
        execute(recovery.onRetryTimer(player.playWhenReady, streamCount(), isOnline()))
    }

    private val statsTick = object : Runnable {
        override fun run() {
            container.recorder.aheadMs = player.totalBufferedDuration
            val nowMs = android.os.SystemClock.elapsedRealtime()
            val playingId = player.currentMediaItem?.mediaId
            if (PositionSave.due(nowMs, lastPositionSave, player.isPlaying, playingId) && playingId != null) {
                lastPositionSave = nowMs
                rememberStation(playingId, player.currentPosition)
            }
            if (player.playWhenReady && nowMs - lastStat >= 10_000L) {
                lastStat = nowMs
                DebugLog.i(
                    "Stat",
                    "${nameOf(currentId)} · ${stateName(player.playbackState)} · буфер ${player.totalBufferedDuration / 1000} с · ${infoKbps} кбит/с ${infoFmt} · ${container.net.describe()}"
                )
            }
            if (SpectrumBus.appForeground) {
                if (player.playWhenReady) {
                    LiveStats.bufferedSec.value = (player.totalBufferedDuration / 1000).toInt().coerceAtLeast(0)
                }
                LiveStats.behindSec.value =
                    if (player.mediaItemCount == 0) 0 else (liveDelay.behindMs(nowMs, player.totalBufferedDuration) / 1000).toInt()
                LiveStats.missedSec.value =
                    if (player.mediaItemCount == 0) 0 else (liveDelay.missedMs(nowMs, player.totalBufferedDuration) / 1000).toInt()
            }
            handler.postDelayed(this, BackgroundPolicy.statsTickMs(player.playWhenReady, container.visibility.visible.value))
        }
    }

    private fun reasonName(r: Int) = when (r) {
        Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> "AUTO"
        Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> "PLAYLIST_CHANGED"
        Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> "REPEAT"
        Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> "SEEK"
        else -> "?$r"
    }

    private fun pwrReason(r: Int) = when (r) {
        Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> "команда пользователя"
        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> "потерян аудиофокус"
        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> "отключены наушники"
        Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE -> "внешнее управление"
        Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM -> "конец элемента"
        else -> "?$r"
    }

    /** Connection / throughput metrics straight from ExoPlayer. */
    private val analytics = object : androidx.media3.exoplayer.analytics.AnalyticsListener {
        override fun onBandwidthEstimate(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, totalLoadTimeMs: Int, totalBytesLoaded: Long, bitrateEstimate: Long) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastBw < 15_000L) return
            lastBw = now
            DebugLog.i("Net", "оценка скорости: ${bitrateEstimate / 1000} кбит/с (загружено ${totalBytesLoaded / 1024} КБ за $totalLoadTimeMs мс)")
        }

        override fun onAudioInputFormatChanged(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            format: androidx.media3.common.Format,
            decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
        ) {
            DebugLog.i("Audio", "формат звука: ${format.sampleMimeType} · кодек ${format.codecs ?: "—"} · ${format.channelCount} кан · ${format.sampleRate} Гц · ${format.bitrate / 1000} кбит/с · ${nameOf(currentId)}")
        }

        override fun onAudioDecoderInitialized(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            DebugLog.i("Audio", "декодер: $decoderName (запуск $initializationDurationMs мс)")
        }

        override fun onAudioSinkError(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, audioSinkError: Exception) {
            DebugLog.e("Audio", "ошибка вывода звука", audioSinkError)
        }

        override fun onAudioCodecError(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, audioCodecError: Exception) {
            DebugLog.e("Audio", "ошибка декодера звука", audioCodecError)
        }

        override fun onAudioUnderrun(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
            DebugLog.w("Audio", "нехватка данных звука (underrun): буфер $bufferSizeMs мс, пауза подачи $elapsedSinceLastFeedMs мс")
        }

        override fun onLoadError(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
            mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData,
            error: java.io.IOException,
            wasCanceled: Boolean,
        ) {
            DebugLog.e("Stream", "ошибка загрузки (отмена=$wasCanceled) ${loadEventInfo.uri}", error)
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val id = mediaItem?.mediaId
            DebugLog.i(
                "Player",
                "смена элемента (причина ${reasonName(reason)}): ${nameOf(id)} · было ${nameOf(currentId)} · индекс ${player.currentMediaItemIndex}/${player.mediaItemCount} · ${mediaItem?.localConfiguration?.uri}"
            )
            if (id != currentId) {
                currentId = id
                resetStationState(id)
                // re-resolve with the current quality preference (playlist URLs may be older)
                if (id != null) handler.post { applyBest() }
                // a restored recording starts at its saved second: keep that, do not overwrite it with 0
                if (id != null) rememberStation(id, if (MediaIds.isRecording(id)) player.currentPosition.coerceAtLeast(0) else 0)
                // a new station loads anyway: the waiting buffer profile costs no extra gap now
                if (pendingProfile) handler.post { if (pendingProfile) rebuildPlayer() }
            }
            execute(if (id != null) recovery.onOpened() else listOf(RecoveryAction.Disarm(RecoveryPolicy.Timer.START)))
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            DebugLog.i("Player", if (isPlaying) "звук идёт: ${nameOf(currentId)}" else "звук остановлен (${stateName(player.playbackState)}, playWhenReady=${player.playWhenReady})")
        }

        // The track title is taken from the stream metadata itself: the player's MediaMetadata keeps the station
        // name of the MediaItem as the title (MediaItem metadata wins over stream metadata in Media3).
        override fun onMetadata(metadata: androidx.media3.common.Metadata) {
            var icy: String? = null
            var id3Title: String? = null
            var id3Artist: String? = null
            for (i in 0 until metadata.length()) {
                when (val e = metadata.get(i)) {
                    is androidx.media3.extractor.metadata.icy.IcyInfo -> icy = e.title
                    is androidx.media3.extractor.metadata.id3.TextInformationFrame -> when (e.id) {
                        "TIT2" -> id3Title = e.values.firstOrNull()
                        "TPE1" -> id3Artist = e.values.firstOrNull()
                    }
                }
            }
            if (icy == null && id3Title == null) return
            val station = findStation(currentId ?: return)?.name
            val track = (icy?.let { IcyMetadata.liveTrack(it, station) } ?: IcyMetadata.id3Track(id3Title, id3Artist))
                ?.let { app.smradio.decodeEntities(it) }
            if (track == liveTrack) return
            liveTrack = track
            DebugLog.i("Track", if (track != null) "название трека: $track" else "не песня: ${(icy ?: id3Title).orEmpty().take(80)}")
            pushExtras()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            DebugLog.i("Player", "состояние ${stateName(playbackState)} · ${nameOf(currentId)}")
            if (lastState == Player.STATE_IDLE && playbackState != Player.STATE_IDLE) {
                liveDelay.onLive(android.os.SystemClock.elapsedRealtime(), player.playWhenReady)
            }
            lastState = playbackState
            execute(
                when (playbackState) {
                    Player.STATE_READY -> recovery.onReady()
                    Player.STATE_BUFFERING -> recovery.onBuffering(
                        playing = player.playWhenReady,
                        autoQuality = settings.quality == QualitySetting.AUTO,
                        now = android.os.SystemClock.elapsedRealtime(),
                    )
                    else -> recovery.onIdle()
                }
            )
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            DebugLog.i("Player", "play=${playWhenReady} (причина ${pwrReason(reason)})")
            val wasPlayWhenReady = lastPlayWhenReady
            lastPlayWhenReady = playWhenReady
            val now = android.os.SystemClock.elapsedRealtime()
            if (playWhenReady) liveDelay.onResume(now) else liveDelay.onPause(now)
            if (!playWhenReady) {
                // a voice message took the focus: play again when it ends (OtherAudio)
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) otherAudio.focusLost(wasPlayWhenReady)
                execute(recovery.onPaused()) // user paused or sleep timer
                if (pendingProfile) handler.post { if (pendingProfile && !player.playWhenReady) rebuildPlayer() }
                // a saved recording resumes where it was paused, also after process death
                val id = player.currentMediaItem?.mediaId
                if (id != null && MediaIds.isRecording(id)) rememberStation(id, player.currentPosition)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            DebugLog.e("Player", "ОШИБКА ${error.errorCodeName} (${error.errorCode}) для ${nameOf(currentId)} · ${error.message} · причина: ${error.cause?.javaClass?.simpleName}: ${error.cause?.message}")
            onStreamFailed()
        }
    }

    override fun onCreate() {
        super.onCreate()
        container = (application as App).container
        DebugLog.i("Service", "сервис воспроизведения создан")
        builtBuffer = settings.buffer
        applyProfile()
        appliedQuality = settings.quality
        player = buildPlayer(builtBuffer)
        session = MediaLibrarySession.Builder(this, player, LibraryCallback()).build()
        netCallback = container.net.listen(handler) { onNetworkAvailable() }
        scope.launch { container.settings.state.collect { onSettingsChanged(it) } }
        scope.launch { container.sleep.endAtMs.collectLatest { end -> if (end != null) runSleepTimer(end) } }
        handler.post(statsTick)
        otherAudio.start()
    }

    /** Another app plays sound without asking for audio focus: duck or pause (hidden menu, D-122). */
    private val otherAudio by lazy {
        OtherAudioWatcher(
            this, handler,
            mode = { OtherAudio.Mode.of(getSharedPreferences(AUDIO_PREFS, MODE_PRIVATE).getString(OTHER_AUDIO_KEY, null)) },
            player = object : OtherAudioWatcher.Target {
                override val isPlaying get() = player.isPlaying
                override fun setVolume(v: Float) { player.volume = v }
                override fun pause() { player.pause() }
                override fun play() { player.play() }
            },
        )
    }

    /** Audio goes through: equalizer -> spectrum tap -> speaker. Buffer behaviour follows [profile]. */
    private fun buildPlayer(profile: BufferProfile): ExoPlayer {
        val httpFactory = OkHttpDataSource.Factory(container.http).setUserAgent(AppContainer.USER_AGENT)
        // the "tee" copies the raw stream for the recorder (REC button) and passes it through unchanged
        val streamFactory = DataSource.Factory { IcyTeeDataSource(httpFactory.createDataSource(), container.recorder.tap) }
        // radio streams go through the tee; saved recordings (content:// and file://) are read from the device
        val dataSourceFactory = DefaultDataSource.Factory(this, streamFactory)
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink? = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(false)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf<AudioProcessor>(EqAudioProcessor(container.eq), FftTapProcessor()))
                .build()
        }
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(profile.maxMs, profile.maxMs, profile.startMs, profile.rebufferMs)
            .setTargetBufferBytes(profile.maxBytes)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        // seeking in a saved raw AAC (.aac, ADTS) file needs the constant bitrate assumption: without it the file is
        // "unseekable" and a seek is silently ignored (a paragraph of the lyrics then played from wherever the song
        // was). Live streams have no known length, so for them nothing changes.
        val extractors = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractors)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(profile.retries))
        return ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .also { it.addListener(playerListener); it.addAnalyticsListener(analytics) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep playing when the user swipes the app away while listening (car use); otherwise stop.
        DebugLog.i("Service", "приложение смахнули из списка, играет=${session?.player?.playWhenReady}")
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        DebugLog.w("Service", "сервис воспроизведения уничтожен")
        handler.removeCallbacksAndMessages(null)
        otherAudio.stop()
        netCallback?.let { container.net.stopListening(it) }
        scope.cancel()
        LiveStats.bufferedSec.value = 0
        LiveStats.behindSec.value = 0
        LiveStats.missedSec.value = 0
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    // ---------------------------------------------------------------- settings

    private fun onSettingsChanged(s: Settings) {
        if (s.buffer != builtBuffer) {
            val from = builtBuffer
            builtBuffer = s.buffer
            applyProfile()
            if (ProfileChange.applyNow(playing = player.playWhenReady)) {
                DebugLog.i("Service", "профиль буфера $from → ${s.buffer}, пересоздаю плеер")
                rebuildPlayer()
            } else {
                pendingProfile = true
                DebugLog.i("Service", "профиль буфера $from → ${s.buffer}: применится на паузе или при смене станции")
            }
        }
        if (s.quality != appliedQuality) {
            DebugLog.i("Service", "качество $appliedQuality → ${s.quality}")
            appliedQuality = s.quality
            recovery.onQualityChanged()
            applyBest()
        }
    }

    private fun applyProfile() {
        recovery.startTimeoutMs = START_TIMEOUT_MS + builtBuffer.startMs
        recovery.stallRestartMs = builtBuffer.stallRestartMs
    }

    /** Buffer profile changed: build a fresh ExoPlayer with the new LoadControl and carry the playlist over. */
    private fun rebuildPlayer() {
        pendingProfile = false
        val old = player
        val items = List(old.mediaItemCount) { old.getMediaItemAt(it) }
        val index = old.currentMediaItemIndex.coerceAtLeast(0)
        val play = old.playWhenReady
        val start = ProfileChange.startPositionMs(old.currentMediaItem?.mediaId, old.currentPosition) ?: C.TIME_UNSET
        execute(recovery.onPlayerRebuilt())
        old.removeListener(playerListener)
        val fresh = buildPlayer(builtBuffer)
        if (items.isNotEmpty()) {
            fresh.setMediaItems(items, index, start)
            fresh.prepare()
            fresh.playWhenReady = play
        }
        player = fresh
        session?.player = fresh
        old.release()
        lastState = Player.STATE_IDLE
        liveDelay.onLive(android.os.SystemClock.elapsedRealtime(), play)
    }

    // ---------------------------------------------------------------- stream choice

    private fun effectiveQuality(): QualityPref = when (settings.quality) {
        QualitySetting.HIGH -> QualityPref.HIGH
        QualitySetting.MEDIUM -> QualityPref.MEDIUM
        QualitySetting.LOW -> QualityPref.LOW
        QualitySetting.AUTO -> {
            val net = container.net
            // slow mobile link -> start one step lower; stalls push further down (autoCap)
            val base = if (net.isCellular && net.downKbps in 1..2_999) 1 else 0
            QualityPref.values()[(base + recovery.autoCap).coerceAtMost(2)]
        }
    }

    private fun streamsFor(station: Station): List<Stream> = StreamSelector.order(station, effectiveQuality())

    private fun findStation(id: String?): Station? = repo.full.stations.find { it.id == id }

    private fun currentUrl(): String? = player.currentMediaItem?.localConfiguration?.uri?.toString()

    /** Switch to the best stream for the current preference if it differs from what is loaded. */
    private fun applyBest() {
        val station = findStation(player.currentMediaItem?.mediaId) ?: return
        val best = streamsFor(station).firstOrNull() ?: return
        if (currentUrl() != best.url) {
            DebugLog.i("Player", "applyBest: ${station.name}: ${currentUrl()} → ${best.url}")
            openStream(station, best)
        } else publish(station, best)
    }

    /** (Re)open [stream] for the current playlist item: stop, swap URL if needed, prepare, play. */
    private fun openStream(station: Station, stream: Stream) {
        DebugLog.i("Player", "открываю поток: ${station.id} «${station.name}» ${stream.format} ${stream.bitrate ?: "?"}K → ${stream.url}")
        player.stop()
        if (currentUrl() != stream.url) {
            player.replaceMediaItem(player.currentMediaItemIndex, station.toMediaItem(stream.url))
        }
        player.prepare()
        player.play()
        liveDelay.onLive(android.os.SystemClock.elapsedRealtime(), true)
        publish(station, stream)
        execute(recovery.onOpened())
    }

    private fun publish(station: Station, stream: Stream) {
        infoKbps = stream.bitrate ?: 0
        infoFmt = stream.format
        infoQuality = stream.quality
        pushExtras()
    }

    private fun statusName(): String = when (recovery.status) {
        RecoveryPolicy.Status.OK -> STATUS_OK
        RecoveryPolicy.Status.RECONNECTING -> STATUS_RECONNECTING
        RecoveryPolicy.Status.OFFLINE -> STATUS_OFFLINE
    }

    private fun pushExtras() {
        errorStationId = if (recovery.failed) errorStationId ?: player.currentMediaItem?.mediaId else null
        pushedStatus = statusName()
        session?.setSessionExtras(Bundle().apply {
            putString(EXTRA_ERROR_STATION, errorStationId)
            putString(EXTRA_STATUS, pushedStatus)
            putInt(EXTRA_KBPS, infoKbps)
            putString(EXTRA_FORMAT, infoFmt)
            putString(EXTRA_QUALITY, infoQuality)
            putString(EXTRA_TRACK, liveTrack)
        })
    }

    private fun resetStationState(stationId: String? = null) {
        container.recorder.onStationChanged(stationId)
        execute(recovery.onReset())
        liveDelay.onLive(android.os.SystemClock.elapsedRealtime(), player.playWhenReady)
        errorStationId = null
        infoKbps = 0
        infoFmt = ""
        infoQuality = ""
        liveTrack = null
        pushExtras()
    }

    /** Saved so the station comes back after process death (app start, headset or car Play button). */
    private fun rememberStation(id: String, positionMs: Long = 0) {
        val last = LastStation(id, List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }, positionMs)
        scope.launch {
            if (MediaIds.isRecording(id)) {
                container.prefs.saveLastRecording(last)
            } else {
                container.prefs.saveLastStation(last)
                container.prefs.saveLastSourceRadio()
            }
        }
    }

    /** Ids that can be put back after process death: stations of the catalog and saved recordings. */
    private fun playableIds(): Set<String> =
        repo.full.stations.map { it.id }.toSet() + container.recordings.items.value.map { MediaIds.recording(it.id) }

    // ---------------------------------------------------------------- recovery

    private fun isOnline() = container.net.isOnline

    /** Number of streams of the current station, null when it is not in the catalog. */
    private fun streamCount(): Int? = findStation(player.currentMediaItem?.mediaId)?.let { streamsFor(it).size }

    private fun timerOf(t: RecoveryPolicy.Timer): Runnable = when (t) {
        RecoveryPolicy.Timer.START -> startTimeout
        RecoveryPolicy.Timer.STALL -> stallRestart
        RecoveryPolicy.Timer.RETRY -> retryRunnable
    }

    /** Carries out what [RecoveryPolicy] decided, then tells the UI if the status changed. */
    private fun execute(actions: List<RecoveryAction>) {
        for (a in actions) when (a) {
            is RecoveryAction.Open -> {
                val station = findStation(player.currentMediaItem?.mediaId) ?: continue
                val stream = streamsFor(station).getOrNull(a.index) ?: continue
                if (a.index > 0) DebugLog.w("Player", "запасной поток #${a.index} для ${station.name}")
                openStream(station, stream)
            }
            RecoveryAction.Reopen -> {
                val station = findStation(player.currentMediaItem?.mediaId) ?: continue
                val stream = station.streams.find { it.url == currentUrl() } ?: streamsFor(station).firstOrNull() ?: continue
                openStream(station, stream)
            }
            RecoveryAction.Stop -> player.stop()
            is RecoveryAction.Arm -> {
                if (a.timer == RecoveryPolicy.Timer.RETRY) {
                    DebugLog.i("Player", "повтор через ${a.delayMs / 1000} с для ${nameOf(currentId)}")
                }
                handler.removeCallbacks(timerOf(a.timer))
                handler.postDelayed(timerOf(a.timer), a.delayMs)
            }
            is RecoveryAction.Disarm -> handler.removeCallbacks(timerOf(a.timer))
            RecoveryAction.LowerQuality -> {
                DebugLog.w("Player", "частые зависания: авто-качество снижено (cap=${recovery.autoCap})")
                handler.post { applyBest() }
            }
        }
        val failedNow = recovery.failed && errorStationId == null
        if (failedNow) DebugLog.e("Player", "все потоки станции не работают: ${nameOf(currentId)} — помечена как недоступная")
        if (statusName() != pushedStatus || failedNow || (!recovery.failed && errorStationId != null)) {
            if (recovery.status == RecoveryPolicy.Status.OFFLINE) DebugLog.w("Player", "нет сети — жду (${nameOf(currentId)})")
            pushExtras()
        }
    }

    private fun onStreamFailed() {
        execute(recovery.onStreamFailed(player.playWhenReady, streamCount(), isOnline()))
    }

    /** The listener asked for the live broadcast: drop everything buffered and open the same stream again. */
    private fun goLive() {
        if (player.mediaItemCount == 0) return
        val behind = liveDelay.behindMs(android.os.SystemClock.elapsedRealtime(), player.totalBufferedDuration) / 1000
        DebugLog.i("Player", "возврат в прямой эфир: ${nameOf(currentId)} (отставание $behind с)")
        player.playWhenReady = true
        execute(recovery.onGoLive(isOnline()))
    }

    private fun onNetworkAvailable() {
        DebugLog.i("Net", "сеть появилась/сменилась; play=${player.playWhenReady}, состояние ${stateName(player.playbackState)}")
        execute(
            recovery.onNetworkAvailable(
                playing = player.playWhenReady,
                hasItem = player.mediaItemCount > 0,
                buffering = player.playbackState == Player.STATE_BUFFERING,
                streamCount = streamCount(),
                online = isOnline(),
            )
        )
    }

    // ---------------------------------------------------------------- sleep timer

    private suspend fun runSleepTimer(endAtMs: Long) {
        try {
            while (true) {
                val left = endAtMs - System.currentTimeMillis()
                if (left <= 0) break
                // gentle fade over the last 15 s
                player.volume = if (left <= FADE_MS) (left.toFloat() / FADE_MS).coerceIn(0f, 1f) else 1f
                delay(if (left > FADE_MS + 1_000) minOf(left - FADE_MS, 30_000L) else 250L)
            }
            player.pause()
            container.sleep.cancel()
        } finally {
            player.volume = 1f
        }
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {

        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(SessionCommand(CMD_GO_LIVE, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction != CMD_GO_LIVE) {
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
            }
            goLive()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(rootItem(), params))

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            // Android Auto and other browsers: favorites, genres, recordings (LibraryTree, plain Kotlin)
            val result = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            scope.launch {
                val favorites = container.prefs.favorites.first()
                val recs = container.recordings.items.value.filter { !it.broken }
                    .map { LibraryTree.Rec(it.id, it.title, it.artist ?: it.stationName, it.timeMs) }
                val nodes = LibraryTree.page(LibraryTree.children(parentId, repo.current, favorites, recs), page, pageSize)
                val fav = getString(R.string.auto_favorites)
                val saved = getString(R.string.auto_recordings)
                result.set(LibraryResult.ofItemList(ImmutableList.copyOf(nodes.map { it.toMediaItem(fav, saved) }), params))
            }
            return result
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val recording = container.recordings.items.value.find { MediaIds.recording(it.id) == mediaId }
            val station = repo.current.stations.find { it.id == mediaId }
            return Futures.immediateFuture(
                when {
                    recording != null -> LibraryResult.ofItem(recording.toMediaItem(), null)
                    station != null -> LibraryResult.ofItem(station.toMediaItem(null), null)
                    else -> LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
                }
            )
        }

        /**
         * Play pressed on a headset, in the car or in the system media controls while the app process was dead:
         * Media3 asks what to resume. The last station is resolved like any other request.
         */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val result = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            scope.launch {
                val last = container.prefs.lastPlayed.first()
                val plan = last?.restore(playableIds())
                if (last == null || plan == null) {
                    result.setException(UnsupportedOperationException("nothing to resume"))
                    return@launch
                }
                val resolved = resolve(plan.ids.map { MediaItem.Builder().setMediaId(it).build() })
                val index = resolved.indexOfFirst { it.mediaId == last.stationId }.coerceAtLeast(0)
                DebugLog.i("Library", "возобновление после перезапуска: ${nameOf(last.stationId)} от ${controller.packageName}")
                val start = if (MediaIds.isRecording(last.stationId) && last.positionMs > 0) last.positionMs else C.TIME_UNSET
                result.set(MediaSession.MediaItemsWithStartPosition(resolved, index, start))
            }
            return result
        }

        /** Controllers send items with only a mediaId; the service picks the real stream URL. */
        private fun resolve(mediaItems: List<MediaItem>): MutableList<MediaItem> {
            val quality = effectiveQuality()
            val stations = repo.full.stations.associateBy { it.id }
            val recordings = container.recordings.items.value.associateBy { MediaIds.recording(it.id) }
            var dropped = 0
            val playable = repo.full.stations.filter { it.playable }
            val resolved = mediaItems.mapNotNull { item ->
                recordings[item.mediaId]?.let { return@mapNotNull it.toMediaItem() }
                // a voice request ("play Power 106" in the car) comes as words, not an id
                val query = item.requestMetadata.searchQuery
                val station = if (item.mediaId.isEmpty() && query != null) {
                    StationSearch.best(query, playable).also { DebugLog.i("Library", "голосовой запрос «$query» → ${it?.let { s -> "${s.id} «${s.name}»" } ?: "ничего"}") }
                } else stations[item.mediaId]
                val url = station?.let { StreamSelector.order(it, quality).firstOrNull()?.url }
                if (station == null || url == null) { dropped++; null } else station.toMediaItem(url)
            }.toMutableList()
            if (dropped > 0) DebugLog.w("Library", "при подготовке списка отброшено $dropped из ${mediaItems.size} станций (нет в каталоге или без потока)")
            return resolved
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            DebugLog.i("Library", "добавление элементов: ${mediaItems.size} (${nameOf(mediaItems.firstOrNull()?.mediaId)}…) от ${controller.packageName}")
            resetStationState(mediaItems.firstOrNull()?.mediaId)
            return Futures.immediateFuture(resolve(mediaItems))
        }

        /**
         * The chosen station is found again by its id after the list was resolved: when the service had to drop some
         * entries, the plain start index would point at a different station (the "previous station plays" symptom).
         */
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val wanted = mediaItems.getOrNull(startIndex)?.mediaId
            DebugLog.i("Library", "ЗАПРОС воспроизведения: ${nameOf(wanted)} · список ${mediaItems.size} · индекс $startIndex · от ${controller.packageName}")
            resetStationState(wanted)
            val resolved = resolve(mediaItems)
            var idx = if (wanted == null) 0 else resolved.indexOfFirst { it.mediaId == wanted }
            if (idx < 0) {
                DebugLog.e("Library", "выбранной станции $wanted нет в подготовленном списке — запуск невозможен, беру первую")
                idx = 0
            } else if (wanted != null && idx != startIndex) {
                DebugLog.w("Library", "индекс исправлен $startIndex → $idx (список был сдвинут)")
            }
            DebugLog.i("Library", "будет играть: ${nameOf(resolved.getOrNull(idx)?.mediaId)} → ${resolved.getOrNull(idx)?.localConfiguration?.uri}")
            // Guard: if the request arrived but the player did not switch, apply the same list to the player directly.
            if (wanted != null && resolved.isNotEmpty()) {
                val token = ++setToken
                val items = resolved.toList()
                handler.postDelayed({
                    if (token != setToken) return@postDelayed
                    val cur = player.currentMediaItem?.mediaId
                    if (cur == wanted) {
                        DebugLog.i("Library", "переключение подтверждено: ${nameOf(cur)}")
                    } else {
                        DebugLog.e(
                            "Library",
                            "ПЛЕЕР НЕ ПЕРЕКЛЮЧИЛСЯ на ${nameOf(wanted)}: играет ${nameOf(cur)} · состояние ${stateName(player.playbackState)} · playWhenReady=${player.playWhenReady} · " +
                                "элементов ${player.mediaItemCount} · индекс ${player.currentMediaItemIndex} · команда смены списка доступна=${player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)} — ставлю список напрямую"
                        )
                        try {
                            player.setMediaItems(items, idx, C.TIME_UNSET)
                            player.prepare()
                            player.play()
                        } catch (t: Throwable) {
                            DebugLog.e("Library", "не удалось поставить станцию напрямую: ${nameOf(wanted)}", t)
                        }
                    }
                }, 700L)
            }
            return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(resolved, idx, startPositionMs))
        }
    }

    companion object {
        /** hidden menu: what to do when another app plays sound ([OtherAudio.Mode]) */
        const val AUDIO_PREFS = "audio"
        const val OTHER_AUDIO_KEY = "other"
        const val START_TIMEOUT_MS = 8_000L
        private const val FADE_MS = 15_000L

        /** Session command: drop the buffer and continue from the live broadcast. */
        const val CMD_GO_LIVE = "app.smradio.GO_LIVE"

        const val EXTRA_ERROR_STATION = "errorStation"
        const val EXTRA_STATUS = "status"
        const val EXTRA_KBPS = "kbps"
        const val EXTRA_FORMAT = "format"
        const val EXTRA_QUALITY = "quality"
        /** the song heard now, from the stream metadata (null: jingle, ad, no titles) */
        const val EXTRA_TRACK = "track"
        const val STATUS_OK = "ok"
        const val STATUS_RECONNECTING = "reconnecting"
        const val STATUS_OFFLINE = "offline"
    }
}
