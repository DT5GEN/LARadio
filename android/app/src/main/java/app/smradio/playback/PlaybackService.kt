package app.smradio.playback

import app.smradio.text.Language
import kotlinx.coroutines.flow.map
import app.smradio.playback.rec.RecState
import app.smradio.text.resolve
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import app.smradio.alarm.AlarmRing
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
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
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import app.smradio.App
import app.smradio.AppContainer
import app.smradio.R
import app.smradio.data.BufferProfile
import app.smradio.data.QualitySetting
import app.smradio.data.Settings
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.debug.DebugLog
import app.smradio.playback.dsp.EqAudioProcessor
import app.smradio.playback.dsp.SoundMeter
import app.smradio.playback.dsp.SpectrumBus
import app.smradio.playback.rec.IcyMetadata
import app.smradio.playback.rec.IcyTeeDataSource
import app.smradio.playback.rec.RecVerify
import app.smradio.playback.rec.describe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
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
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null
    /** what the session sees: the player with the song in its metadata (D-144) */
    private var shown: TrackMetadataPlayer? = null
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
    /** what the screens are told beside the player: status, stream, the song heard now ([SessionExtras]) */
    private var extras = SessionExtras()
    /** the stream of the station that plays; null for a recording */
    private var chosen: Stream? = null
    /** which stream of a station plays for the quality setting ([StreamChooser], plain decisions) */
    private val chooser = StreamChooser(
        stations = { repo.full.stations },
        setting = { settings.quality },
        slowLink = { container.network.monitor.let { it.isCellular && it.downKbps in 1..2_999 } },
        autoCap = { recovery.autoCap },
    )

    private fun stateName(s: Int) = PlayerNames.state(s)

    private fun nameOf(id: String?): String = id?.let { (findStation(it)?.name ?: recordingName(it))?.let { n -> "$id «$n»" } ?: id } ?: "—"

    /** The song of a recording's id, for the log. */
    private fun recordingName(id: String): String? = recordingOf(id)?.let { listOfNotNull(it.artist, it.title).joinToString(" — ") }

    private fun recordingOf(id: String) = container.recording.find(id)

    /** play was requested before the latest change (Android reports a focus loss also to an already paused player) */
    private var lastPlayWhenReady = false
    private var lastStat = 0L
    private var lastPositionSave = 0L
    /** the countries of the listener's tabs */
    private var tabs: List<String> = emptyList()

    private val settings: Settings get() = container.settings.state.value
    private val repo get() = container.network.catalog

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
        execute(recovery.onRetryTimer(player.playWhenReady, streamCount(), isOnline(), background = !container.visibility.visible.value))
    }

    /**
     * Paused because the network was gone for long in the background, or because Android refused the foreground
     * (06.12 crash): playback goes on by itself when the app is opened again and the network is there.
     */
    private var pausedForNetwork = false

    private val statsTick = object : Runnable {
        override fun run() {
            container.recording.recorder.aheadMs = player.totalBufferedDuration
            container.recording.recorder.behindMs = if (player.mediaItemCount == 0) 0 else liveDelay.behindMs(android.os.SystemClock.elapsedRealtime(), player.totalBufferedDuration)
            container.header.country.tick(android.os.SystemClock.elapsedRealtime(), if (player.isPlaying) findStation(currentId)?.region else null, tabs)
            val nowMs = android.os.SystemClock.elapsedRealtime()
            val playingId = player.currentMediaItem?.mediaId
            tickOffer(nowMs, playingId)
            if (PositionSave.due(nowMs, lastPositionSave, player.isPlaying, playingId) && playingId != null) {
                lastPositionSave = nowMs
                rememberStation(playingId, player.currentPosition)
            }
            if (player.playWhenReady && nowMs - lastStat >= 10_000L) {
                lastStat = nowMs
                DebugLog.i(
                    "Stat",
                    "${nameOf(currentId)} · ${stateName(player.playbackState)} · буфер ${player.totalBufferedDuration / 1000} с · ${extras.kbps} кбит/с ${extras.format} · ${container.network.monitor.describe()}"
                )
            }
            if (SpectrumBus.appForeground) {
                // in a pause it goes on filling up to its limit: the number stood at what it was when the pause began
                LiveStats.bufferedSec.value = if (player.mediaItemCount == 0) 0 else (player.totalBufferedDuration / 1000).toInt().coerceAtLeast(0)
                LiveStats.behindSec.value =
                    if (player.mediaItemCount == 0) 0 else (liveDelay.behindMs(nowMs, player.totalBufferedDuration) / 1000).toInt()
                LiveStats.missedSec.value =
                    if (player.mediaItemCount == 0) 0 else (liveDelay.missedMs(nowMs, player.totalBufferedDuration) / 1000).toInt()
            }
            handler.postDelayed(this, BackgroundPolicy.statsTickMs(player.playWhenReady, container.visibility.visible.value))
        }
    }

    private val offline = OfflineOffer()

    private fun ownRecordings() = OwnRecordings.good(container.recording.store.items.value)

    /** No network and nothing left to play: the panel offers the recordings, later the radio (D-229). */
    private fun tickOffer(nowMs: Long, playingId: String?) {
        val before = offline.offer
        val now = offline.tick(
            nowMs,
            recording = playingId != null && MediaIds.isRecording(playingId),
            wanted = playingId != null && (player.playWhenReady || pausedForNetwork),
            silent = player.playbackState != Player.STATE_READY,
            online = isOnline(),
            hasRecordings = ownRecordings().isNotEmpty(),
        )
        if (now != before) DebugLog.i("Offline", when (now) {
            OfflineOffer.Offer.RECORDINGS -> "тишина без сети ${OfflineOffer.SILENCE_MS / 1000} с — предлагаю записи (${nameOf(playingId)})"
            OfflineOffer.Offer.RADIO -> "сеть вернулась, играют записи — предлагаю радио"
            OfflineOffer.Offer.NONE -> "предложение убрано: сеть ${if (isOnline()) "есть" else "нет"}, играет ${nameOf(playingId)}"
        })
        if (now != extras.offer) { extras = extras.copy(offer = now); pushExtras() }
    }

    /** "Recordings" in the notification, while they are offered. */
    private fun playRecordings() {
        if (offline.offer != OfflineOffer.Offer.RECORDINGS) return
        val own = ownRecordings().associateBy { it.id }
        val items = OwnRecordings.order(own.values, findStation(currentId)).mapNotNull { own[it]?.toMediaItem(palette()) }
        if (items.isEmpty()) return
        DebugLog.i("Offline", "уведомление: включить записи, ${items.size}")
        player.shuffleModeEnabled = false
        player.setMediaItems(items, 0, C.TIME_UNSET)
        player.prepare()
        player.play()
    }

    private fun reasonName(r: Int) = PlayerNames.transition(r)

    private fun pwrReason(r: Int) = PlayerNames.playWhenReadyReason(r)

    /** which decoder goes first, see [onSoundLost] */
    private val decoders = DecoderFallback()

    private val analytics = PlaybackAnalyticsLog(output = { AudioOutput.describe(this) }, onSeries = ::onSoundLost) { nameOf(currentId) }

    /**
     * A recording stutters although nothing is missing (log 22.12): another decoder goes on from the same place. A live
     * station keeps its decoder, a restart would drop its buffer.
     */
    private fun onSoundLost(mime: String, decoder: String) {
        val id = currentId ?: return
        val rec = recordingOf(id) ?: return
        when (decoders.onSeries(id, mime, decoder)) {
            DecoderFallback.Step.REPLACE -> {
                DebugLog.w("Audio", "запись заикается, меняю декодер $decoder на программный: ${nameOf(id)}")
                handler.post {
                    if (currentId != id) return@post
                    analytics.onSongOver(nameOf(id))
                    player.stop()
                    player.prepare()
                }
            }
            DecoderFallback.Step.FILE -> DebugLog.w("Audio", "и программный декодер $decoder теряет звук — дело в файле: ${nameOf(id)}")
            DecoderFallback.Step.NOTHING -> return
        }
        scope.launch(Dispatchers.IO) {
            val chain = RecVerify.frames(this@PlaybackService, rec.uri, rec.fileName)
            DebugLog.i("Audio", "файл ${rec.fileName}: ${chain?.describe() ?: "кадры не проверить"}")
            if (chain != null) container.recording.store.update(rec.id) { it.copy(lostFrames = chain.lost) }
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
                analytics.onSongOver(nameOf(currentId))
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
            container.sounds.value = isPlaying
            LiveStats.air.onSound(isPlaying, android.os.SystemClock.elapsedRealtime())
            DebugLog.i("Player", if (isPlaying) "звук идёт: ${nameOf(currentId)} · вывод: ${AudioOutput.describe(this@PlaybackService)}" else "звук остановлен (${stateName(player.playbackState)}, playWhenReady=${player.playWhenReady})")
            otherAudio.soundChanged()
        }

        // The track title is taken from the stream metadata itself: the player's MediaMetadata keeps the station
        // name of the MediaItem as the title (MediaItem metadata wins over stream metadata in Media3).
        override fun onMetadata(metadata: androidx.media3.common.Metadata) {
            var icy: String? = null
            var icyRaw: ByteArray? = null
            var id3Title: String? = null
            var id3Artist: String? = null
            for (i in 0 until metadata.length()) {
                when (val e = metadata.get(i)) {
                    is androidx.media3.extractor.metadata.icy.IcyInfo -> { icy = e.title; icyRaw = e.rawMetadata }
                    is androidx.media3.extractor.metadata.id3.TextInformationFrame -> when (e.id) {
                        "TIT2" -> id3Title = e.values.firstOrNull()
                        "TPE1" -> id3Artist = e.values.firstOrNull()
                    }
                }
            }
            if (icy == null && id3Title == null) return
            // the recorder reads the title the way it read it from the stream, so it finds its own mark
            (icyRaw?.let { IcyMetadata.streamTitle(it) } ?: IcyMetadata.id3Track(id3Title, id3Artist))?.let(container.recording.recorder::onHeard)
            val station = findStation(currentId ?: return)?.name
            val track = (icy?.let { IcyMetadata.liveTrack(it, station) } ?: IcyMetadata.id3Track(id3Title, id3Artist))
                ?.let { app.smradio.decodeEntities(it) }
            if (track == extras.track) return
            extras = extras.copy(track = track)
            DebugLog.i("Track", if (track != null) "название трека: $track" else "не песня: ${(icy ?: id3Title).orEmpty().take(80)}")
            pushExtras()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            DebugLog.i("Player", "состояние ${stateName(playbackState)} · ${nameOf(currentId)}")
            if (lastState == Player.STATE_IDLE && playbackState != Player.STATE_IDLE) {
                onStreamOpened(player.playWhenReady)
            }
            lastState = playbackState
            if (playbackState == Player.STATE_IDLE) container.recording.recorder.onPlayerEmptied()
            execute(
                when (playbackState) {
                    Player.STATE_READY -> recovery.onReady()
                    Player.STATE_BUFFERING -> recovery.onBuffering(
                        playing = player.playWhenReady,
                        autoQuality = settings.quality == QualitySetting.AUTO,
                        now = android.os.SystemClock.elapsedRealtime(),
                    )
                    // a live station never ends: its server closed the stream (log 20.12 14:38, silence until a press)
                    Player.STATE_ENDED -> recovery.onStreamFailed(player.playWhenReady, streamCount(), isOnline())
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
            if (playWhenReady) { pausedForNetwork = false; otherAudio.played() }
            if (!playWhenReady) {
                // after a voice message, a video or music the radio plays again (OtherAudio)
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
        session = MediaLibrarySession.Builder(this, forSession(player), PlaybackLibraryCallback(libraryHost))
            // a tap on the notification or the lock-screen player brings the app back (D-142)
            .apply { openAppIntent()?.let { setSessionActivity(it) } }
            // the retro cover is drawn here, not loaded from the network (D-143)
            .setBitmapLoader(RetroArtworkLoader(this, androidx.media3.datasource.DataSourceBitmapLoader(this)) { findStation(it) })
            .build()
        sessionButtons.start()
        // the names of the genres and of the folders in the car
        scope.launch { Language.now.drop(1).collect { session?.notifyChildrenChanged(LibraryTree.ROOT, Int.MAX_VALUE, null) } }
        netCallback = container.network.monitor.listen(handler) { onNetworkAvailable() }
        scope.launch { container.settings.state.collect { onSettingsChanged(it) } }
        scope.launch { container.sleep.endAtMs.collectLatest { end -> if (end != null) runSleepTimer(end) } }
        scope.launch { container.prefs.selectedRegions.collect { tabs = it } }
        handler.post(statsTick)
        otherAudio.start()
        // the alarm rings with players of its own; it is not to be followed by the radio that played before it
        scope.launch {
            AlarmRing.now.map { it != null }.distinctUntilChanged().drop(1).filter { it }.collect {
                if (player.playWhenReady) { DebugLog.i("Service", "звонит будильник — пауза"); otherAudio.pausedByListener(); player.pause() }
            }
        }
        // Android 12+ refuses to bring a service back to the foreground from the background: pause instead of crashing
        setListener(object : androidx.media3.session.MediaSessionService.Listener {
            override fun onForegroundServiceStartNotAllowedException() {
                DebugLog.e("Service", "система не дала вернуть воспроизведение на передний план из фона — пауза до открытия приложения")
                pauseForNetwork()
            }
        })
        scope.launch { container.visibility.visible.collect { if (it) resumeAfterNetworkPause() } }
        scope.launch { container.recording.runningShows.running.collect { handler.post { showNowPlaying() } } }
        scope.launch {
            container.recording.recorder.air.collect {
                handler.post {
                    val now = extras.with(container.recording.recorder.air.value, chosen?.format ?: return@post)
                    if (now != extras) { extras = now; pushExtras() }
                }
            }
        }
        scope.launch { container.recording.recorder.state.map { refusal(it) }.distinctUntilChanged().collect { handler.post { showNowPlaying() } } }
    }

    private fun pauseForNetwork() {
        pausedForNetwork = true
        player.pause()
    }

    /** The app is on screen again: what was paused for the network plays on (the foreground is allowed now). */
    private fun resumeAfterNetworkPause() {
        if (!pausedForNetwork || !isOnline() || player.currentMediaItem == null) return
        pausedForNetwork = false
        DebugLog.i("Player", "приложение открыто и сеть есть — продолжаю ${nameOf(currentId)}")
        player.prepare()
        otherAudio.byItself { player.play() }
    }

    /** the colour of the interface: the cover is drawn in it */
    private fun palette() = displayPrefs.palette
    private val displayPrefs by lazy { app.smradio.display.DisplayPrefs(this) }

    /** The lines of the notification player: the song and the station, or the station and its frequency (D-144). */
    private fun showNowPlaying() {
        val item = player.currentMediaItem
        val id = item?.mediaId
        if (id == null || MediaIds.isRecording(id)) { shown?.show(null); return }
        val name = findStation(id)?.name ?: item.mediaMetadata.title?.toString().orEmpty()
        shown?.show(NowPlayingText.of(extras.track, name, item.mediaMetadata.albumTitle?.toString()).withStatus(refusal(container.recording.recorder.state.value)?.resolve(this) ?: scheduledStatus()))
    }

    /** REC was pressed in the shade or on the lock screen and nothing is recorded: the answer is there too. */
    private fun refusal(rec: RecState) = rec.message.takeIf { rec.refusedAt != null }

    /** "● ЗАПИСЬ · station до 19:32" while a scheduled recording runs: the notification says what the app is busy with. */
    private fun scheduledStatus(): String? {
        val show = container.recording.runningShows.running.value.firstOrNull() ?: return null
        val until = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(show.endMs))
        return getString(R.string.notification_scheduled_recording, show.stationName, until)
    }

    /** The launcher's own intent: brings the running app to the front instead of opening a second copy. */
    private fun openAppIntent(): PendingIntent? {
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return null
        return PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** What the session callback ([PlaybackLibraryCallback]) may use of the service. */
    private val libraryHost = object : PlaybackLibraryCallback.Host {
        override val context: Context get() = this@PlaybackService
        override val container: AppContainer get() = this@PlaybackService.container
        override val scope: CoroutineScope get() = this@PlaybackService.scope
        override val handler: Handler get() = this@PlaybackService.handler
        override fun player(): Player = player
        override fun quality(): QualityPref = chooser.quality()
        override fun nameOf(id: String?): String = this@PlaybackService.nameOf(id)
        override fun goLive() = this@PlaybackService.goLive()
        override fun resetStationState(id: String?) = this@PlaybackService.resetStationState(id)
        override fun playableIds(): Set<String> = this@PlaybackService.playableIds()
        override fun sessionButton(action: String): Boolean = sessionButtons.handle(action)
        override fun palette() = this@PlaybackService.palette()
    }

    /** REC and TXT beside play/pause in the notification and on the lock screen (D-141). */
    private val sessionButtons by lazy { SessionButtonsController(this, container, scope, ::playRecordings) { session } }

    /** Another app plays sound without asking for audio focus: duck or pause (settings, D-122). */
    private val otherAudio by lazy {
        val choice = SharedOtherAudio(this)
        OtherAudioWatcher(
            this, handler,
            mode = { choice.mode },
            afterMusic = { choice.afterMusic },
            player = object : OtherAudioWatcher.Target {
                override val isPlaying get() = player.isPlaying
                override val wantsToPlay get() = OtherAudio.wantsToPlay(
                    playWhenReady = player.playWhenReady,
                    suppressed = player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE,
                    loaded = player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING,
                    retrying = recovery.retrying,
                )
                override fun setVolume(v: Float) { player.volume = v }
                override fun pause() { player.pause() }
                override fun play() {
                    // paused while it reconnected: the stream is not there, play alone would stay silent
                    if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
                        player.prepare()
                        execute(recovery.onOpened())
                    }
                    player.play()
                }
            },
        )
    }

    /**
     * The player as the session sees it: with the song in its metadata; a pause pressed there is the listener's own, and
     * so is a play. A play in a player that Android has silenced for a while changes nothing in it that is reported: without
     * this the watcher took the sound for one nobody asked for and paused it for the mic, and only the second press worked.
     */
    private fun forSession(p: Player) = TrackMetadataPlayer(
        p, onPause = { otherAudio.pausedByListener() }, onPlay = { if (p.playWhenReady) otherAudio.played() },
    ).also { shown = it }

    /** Audio goes through: equalizer -> meter of the bars -> speaker. Buffer behaviour follows [profile]. */
    private fun buildPlayer(profile: BufferProfile): ExoPlayer {
        val httpFactory = OkHttpDataSource.Factory(container.network.http).setUserAgent(AppContainer.USER_AGENT)
        // the "tee" copies the raw stream for the recorder (REC button) and passes it through unchanged
        val streamFactory = DataSource.Factory { IcyTeeDataSource(httpFactory.createDataSource(), container.recording.recorder.tap) }
        // radio streams go through the tee; saved recordings (content:// and file://) are read from the device
        val dataSourceFactory = DefaultDataSource.Factory(this, streamFactory)
        val meter = SoundMeter().also { SpectrumBus.levels = it }
        val renderersFactory = object : DefaultRenderersFactory(this) {
            init {
                setMediaCodecSelector { mime, secure, tunneling ->
                    decoders.order(mime, MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling)) { it.name }
                }
            }

            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink? = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(false)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(arrayOf<AudioProcessor>(EqAudioProcessor(container.eq, meter), meter.tap))
                .build()
                .let(meter::sink)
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
        container.sounds.value = false
        clearListener()
        handler.removeCallbacksAndMessages(null)
        otherAudio.stop()
        netCallback?.let { container.network.monitor.stopListening(it) }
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
        container.recording.recorder.onPlayerEmptied()
        session?.player = forSession(fresh)
        old.release()
        lastState = Player.STATE_IDLE
        onStreamOpened(play)
    }

    // ---------------------------------------------------------------- stream choice

    private fun streamsFor(station: Station): List<Stream> = chooser.streams(station)

    private fun findStation(id: String?): Station? = chooser.station(id)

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
            player.replaceMediaItem(player.currentMediaItemIndex, station.toMediaItem(stream.url, palette()))
        }
        player.prepare()
        player.play()
        onStreamOpened(true)
        publish(station, stream)
        execute(recovery.onOpened())
    }

    /** What comes next is the live broadcast; [playing]: play was requested. */
    private fun onStreamOpened(playing: Boolean) {
        val now = android.os.SystemClock.elapsedRealtime()
        liveDelay.onLive(now, playing)
        LiveStats.air.onOpened(now, sounding = player.isPlaying)
    }

    private fun publish(station: Station, stream: Stream) {
        chosen = stream
        container.recording.recorder.onStreamChosen(stream.url, stream.bitrate ?: 0)
        extras = extras.with(container.recording.recorder.air.value, stream.format)
        pushExtras()
    }

    private fun statusName(): String = when (recovery.status) {
        RecoveryPolicy.Status.OK -> STATUS_OK
        RecoveryPolicy.Status.RECONNECTING -> STATUS_RECONNECTING
        RecoveryPolicy.Status.OFFLINE -> STATUS_OFFLINE
    }

    private fun pushExtras() {
        val failedId = if (recovery.failed) extras.errorStationId ?: player.currentMediaItem?.mediaId else null
        extras = extras.copy(errorStationId = failedId, status = statusName())
        session?.setSessionExtras(extras.toBundle())
        sessionButtons.onSong(player.currentMediaItem?.mediaId, extras.track)
        sessionButtons.offline.value = extras.offer == OfflineOffer.Offer.RECORDINGS
        showNowPlaying()
    }

    private fun resetStationState(stationId: String? = null) {
        container.recording.recorder.onStationChanged(stationId)
        execute(recovery.onReset())
        LiveStats.air.onStation(stationId)
        onStreamOpened(player.playWhenReady)
        chosen = null
        extras = SessionExtras()
        pushExtras()
    }

    /** Saved so the station comes back after process death (app start, headset or car Play button). */
    private fun rememberStation(id: String, positionMs: Long = 0) {
        // it may not be read any more by then
        if (MediaIds.isOpened(id)) return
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
        repo.full.stations.map { it.id }.toSet() + container.recording.store.items.value.map { MediaIds.recording(it.id) }

    // ---------------------------------------------------------------- recovery

    private fun isOnline() = container.network.monitor.isOnline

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
            RecoveryAction.GiveUp -> {
                DebugLog.w("Player", "сети нет ${RecoveryPolicy.OFFLINE_POLLS_IN_BACKGROUND * RecoveryPolicy.OFFLINE_POLL_MS / 60_000} мин, приложение свёрнуто — пауза; продолжу, когда приложение откроют (${nameOf(currentId)})")
                pauseForNetwork()
            }
            RecoveryAction.LowerQuality -> {
                DebugLog.w("Player", "частые зависания: авто-качество снижено (cap=${recovery.autoCap})")
                handler.post { applyBest() }
            }
        }
        val failedNow = recovery.failed && extras.errorStationId == null
        if (failedNow) DebugLog.e("Player", "все потоки станции не работают: ${nameOf(currentId)} — помечена как недоступная")
        if (statusName() != extras.status || failedNow || (!recovery.failed && extras.errorStationId != null)) {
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
                player.volume = SleepFade.volume(left)
                delay(SleepFade.nextCheckMs(left))
            }
            player.pause()
            otherAudio.pausedByListener()
            container.sleep.cancel()
        } finally {
            player.volume = 1f
        }
    }

    companion object {
        const val START_TIMEOUT_MS = 8_000L

        /** Session command: drop the buffer and continue from the live broadcast. */
        const val CMD_GO_LIVE = "app.smradio.GO_LIVE"

        const val EXTRA_ERROR_STATION = "errorStation"
        const val EXTRA_STATUS = "status"
        const val EXTRA_KBPS = "kbps"
        const val EXTRA_FORMAT = "format"
        /** the song heard now, from the stream metadata (null: jingle, ad, no titles) */
        const val EXTRA_TRACK = "track"
        const val EXTRA_OFFER = "offer"
        const val STATUS_OK = "ok"
        const val STATUS_RECONNECTING = "reconnecting"
        const val STATUS_OFFLINE = "offline"
    }
}
