package app.smradio.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.smradio.App
import app.smradio.AppContainer
import app.smradio.R
import app.smradio.data.QualitySetting
import app.smradio.debug.DebugLog
import app.smradio.playback.MediaIds
import app.smradio.playback.PlaybackService
import app.smradio.playback.StreamChooser
import app.smradio.playback.rec.Recording
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow

/** The ring as its screen sees it; it lives as long as it rings. */
data class AlarmRing(val alarm: Alarm, val track: String? = null, val phase: AlarmFlow.Phase = AlarmFlow.Phase.WAITING) {
    companion object {
        /** null: nothing rings */
        val now = MutableStateFlow<AlarmRing?>(null)
    }
}

/**
 * The ring. [AlarmFlow] says what must be heard, the service does it ten times a second. It has players of its own and
 * does not touch the usual one but to pause it; the radio, the recordings and all the rest of the app may fail: each is
 * asked for behind a guard, and what is not there counts as silent.
 */
@OptIn(UnstableApi::class)
class AlarmService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val mark by lazy { RingMark(this) }
    private val app get() = application as App

    private var flow: AlarmFlow? = null
    private var alarm = Alarm()
    private var ringId = MAIN
    private var songs: List<Recording> = emptyList()
    private var streams: List<String> = emptyList()
    private var source: DataSource.Factory? = null
    private var tune: TuneVoice? = null
    private var radio: RadioVoice? = null
    private var song: SongVoice? = null
    private var turn = -1
    private var songNow: String? = null
    private var phase: AlarmFlow.Phase? = null
    private var watched = 0L
    private var focus: AudioFocusRequest? = null
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    /** the volume of the alarms the listener had, when it was at nothing */
    private var volumeBefore: Int? = null
    private var inCall = false
    private var quiet = false

    private var way: ListenableFuture<MediaController>? = null
    /** the ring gives way to the usual player; null: not asked for */
    private var hand: HandOver? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getStringExtra(AlarmReceiver.ID)
        val stored = app.alarms.find(id ?: MAIN)
        if (flow == null && intent?.action != RING && intent != null) { front(stored ?: alarm, rings = false); quit(); return START_NOT_STICKY }
        when (intent?.action) {
            STOP -> stop("выключен")
            SNOOZE -> {
                val now = System.currentTimeMillis()
                app.alarms.save(AlarmTime.snooze(alarm.copy(id = AlarmBook.AGAIN, days = emptySet()), now))
                stop("ещё 10 минут")
            }
            LISTEN -> listen()
            else -> {
                val test = intent?.getBooleanExtra(TEST, false) == true
                val crashed = flow == null && mark.read() == (id ?: MAIN)
                val go = test || crashed || (stored != null && isDue(stored))
                front(if (flow != null) alarm else stored ?: app.alarms.find(MAIN) ?: alarm, rings = go || flow != null)
                if (flow != null) settle(id, stored) else if (go) begin(id ?: MAIN, stored, test, crashed) else {
                    DebugLog.w(TAG, "звонок не начат: будильника $id на это время нет")
                    quit()
                    return START_NOT_STICKY
                }
            }
        }
        return START_REDELIVER_INTENT
    }

    /** An alarm that comes while another rings has rung too. */
    private fun settle(id: String?, stored: Alarm?) {
        if (id == null || stored == null || !isDue(stored)) return
        DebugLog.i(TAG, "уже звонит — второй звонок не начинаю")
        app.alarms.save(AlarmTime.passed(stored, System.currentTimeMillis()))
    }

    private fun isDue(a: Alarm): Boolean = a.enabled && a.due.let { it != null && it <= System.currentTimeMillis() + 5_000 }

    private fun begin(id: String, stored: Alarm?, test: Boolean, crashed: Boolean) {
        alarm = stored ?: app.alarms.find(MAIN) ?: Alarm()
        ringId = id
        // the next day is set and the ring is written down before anything that may fail
        if (stored != null && isDue(stored)) app.alarms.save(AlarmTime.passed(stored, System.currentTimeMillis()))
        mark.write(id)
        DebugLog.i(TAG, "ЗВОНОК ${AlarmStore.describe(alarm)}" + (if (test) " · проверка" else "") + (if (crashed) " · после сбоя, только мелодия" else "") + (if (app.unlocked) "" else " · телефон ещё не разблокирован"))
        guarded("громкость") { raiseVolume() }
        // the tune first of all: whatever comes later takes its time
        guarded("мелодия") { tune = TuneVoice(this, alarm.tune).also { it.loud(if (alarm.gently) 0.1f else 1f) } }
        guarded("сон") { holdAwake() }
        AlarmRing.now.value = AlarmRing(alarm)
        guarded("чужой звук") { requestFocus() }
        if (!crashed) guarded("станция и записи") { prepareSources() }
        flow = AlarmFlow(SystemClock.elapsedRealtime(), radio = streams.isNotEmpty(), order = songs.map { it.id }, gently = alarm.gently)
        if (app.seen) guarded("экран") { startActivity(Intent(this, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        handler.post(tick)
    }

    private fun prepareSources() {
        if (!app.unlocked) { streams = alarm.streams; return }
        val c = app.container
        val net = c.network
        source = OkHttpDataSource.Factory(net.http).setUserAgent(AppContainer.USER_AGENT)
        val chooser = StreamChooser({ net.catalog.full.stations }, { runCatching { c.settings.state.value.quality }.getOrDefault(QualitySetting.AUTO) }, { net.monitor.isCellular && net.monitor.downKbps in 1..2_999 }, { 0 })
        streams = chooser.station(alarm.stationId)?.let(chooser::streams)?.map { it.url }.orEmpty().ifEmpty { alarm.streams }
        if (alarm.instead == Alarm.Instead.RECORDINGS) {
            songs = shuffled()
        }
        DebugLog.i(TAG, "потоков: ${streams.size} · своих записей: ${songs.size} · сеть: ${net.monitor.describe()}")
    }

    private fun shuffled(): List<Recording> {
        val all = app.container.recording.store.items.value.filter { !it.broken }
        return all.filter { it.kind == "song" }.ifEmpty { all }.shuffled()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (flow == null) return
            guarded("шаг") { step() }
            handler.postDelayed(this, 100)
        }
    }

    private fun step() {
        val f = flow ?: return
        val now = SystemClock.elapsedRealtime()
        val call = audio.mode.let { it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_IN_COMMUNICATION || it == AudioManager.MODE_RINGTONE }
        if (call != inCall) { inCall = call; DebugLog.i(TAG, if (call) "идёт разговор" else "разговор окончен") }
        val s = f.tick(now, AlarmFlow.Heard(radio?.sounds == true, song?.track() ?: AlarmFlow.Track.LOADING, call))
        if (s.quiet != quiet) { quiet = s.quiet; DebugLog.i(TAG, if (quiet) "из-за разговора тихо" else if (call) "разговор шёл ещё до звонка: минута прошла, громкость растёт" else "снова громко") }
        if (s.phase != phase) {
            phase = s.phase
            DebugLog.i(TAG, "сейчас: " + when (s.phase) {
                AlarmFlow.Phase.WAITING -> "мелодия, радио подключается"
                AlarmFlow.Phase.RADIO -> "радио «${alarm.stationName}»"
                AlarmFlow.Phase.RECORDINGS -> "свои записи"
                AlarmFlow.Phase.TUNE -> "мелодия"
            })
            show { it.copy(phase = s.phase, track = if (s.phase == AlarmFlow.Phase.RADIO) it.track else null) }
        }
        tune?.loud(hand.let { if (it == null) s.tune else it.tune(s.tune) })
        guarded("радио") { radio(s.radio) }
        guarded("запись") { song(s) }
        if (now - watched > 10_000) {
            watched = now
            mark.write(ringId)
            RingMark.watch(this, ringId, System.currentTimeMillis() + 20_000)
            holdAwake()
        }
        handOver(now)
    }

    private fun radio(v: Float?) {
        if (v == null) { radio?.release(); radio = null; return }
        val r = radio ?: RadioVoice(this, streams, source, alarm.stationName) { t -> DebugLog.i(TAG, "песня: $t"); show { it.copy(track = t) } }.also { radio = it }
        r.tick(v)
    }

    private fun song(s: AlarmFlow.Scene) {
        val id = s.recording
        if (id == null) { song?.release(); song = null; return }
        val v = song ?: SongVoice(this).also { song = it }
        if (turn != s.turn) {
            turn = s.turn
            songNow = id
            val r = songs.first { it.id == id }
            DebugLog.i(TAG, "запись: ${r.fileName}")
            v.open(r.uri)
            show { it.copy(track = listOfNotNull(r.artist, r.title).joinToString(" - ")) }
        }
        v.loud(s.recordingLoud)
    }

    private fun show(change: (AlarmRing) -> AlarmRing) { AlarmRing.now.value = AlarmRing.now.value?.let(change) }

    /** "Listen on": the usual player takes over as music; the ring leaves when that one sounds ([HandOver]). */
    private fun listen() {
        if (way != null) return
        DebugLog.i(TAG, "слушать дальше")
        if (!app.unlocked) return stop("слушать дальше: телефон ещё не разблокирован")
        val playing = if (phase == AlarmFlow.Phase.RECORDINGS) songs.find { it.id == songNow } else null
        val stations = app.container.network.catalog.full.stations
        val here = stations.find { it.id == alarm.stationId }
        if (songs.isEmpty()) guarded("записи") { songs = shuffled() }
        if (playing == null && here == null && songs.isEmpty()) return stop("слушать дальше: нечего")
        hand = HandOver(SystemClock.elapsedRealtime(), station = playing != null || here != null, recordings = songs.isNotEmpty())
        dropFocus()
        way = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
        if (playing != null) usual(songs.map { MediaIds.recording(it.id) }, songs.indexOf(playing), song?.positionMs ?: C.TIME_UNSET)
        else if (here != null) {
            val genre = here.genres.firstOrNull()
            val ids = stations.filter { it.playable && it.region == here.region && (genre == null || genre in it.genres) }.map { it.id }.let { if (here.id in it) it else listOf(here.id) + it }
            usual(ids, ids.indexOf(here.id), C.TIME_UNSET)
        }
    }

    /** The usual player is to play [ids]. */
    private fun usual(ids: List<String>, at: Int, from: Long) {
        val f = way ?: return
        f.addListener({
            guarded("слушать дальше") {
                f.get().run {
                    setMediaItems(ids.map { MediaItem.Builder().setMediaId(it).build() }, at, from)
                    prepare()
                    play()
                }
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun handOver(now: Long) {
        val f = way ?: return
        when (hand?.tick(now, plays = f.isDone && runCatching { f.get().isPlaying }.getOrDefault(false))) {
            HandOver.Step.DONE -> stop("играет обычный плеер")
            HandOver.Step.RECORDINGS -> {
                DebugLog.w(TAG, "слушать дальше: станция не заиграла — свои записи вперемешку, ${songs.size}")
                usual(songs.map { MediaIds.recording(it.id) }, 0, C.TIME_UNSET)
            }
            HandOver.Step.GIVE_UP -> stop("обычный плеер не заиграл")
            HandOver.Step.WAIT, null -> {}
        }
    }

    private fun stop(why: String) {
        DebugLog.i(TAG, "звонок окончен: $why")
        quit()
    }

    /** Everything is let go; also when nothing has begun. */
    private fun quit() {
        flow = null
        handler.removeCallbacks(tick)
        mark.clear()
        RingMark.unwatch(this)
        release()
        AlarmRing.now.value = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun release() {
        for (free in listOf<() -> Unit>({ tune?.release() }, { radio?.release() }, { song?.release() }, ::dropFocus, { way?.let(MediaController::releaseFuture) }, { volumeBefore?.let { audio.setStreamVolume(AudioManager.STREAM_ALARM, it, 0) } }, { wake?.release() }, { wifi?.release() })) guarded("конец", free)
        tune = null; radio = null; song = null; way = null; hand = null; volumeBefore = null; wake = null; wifi = null
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (flow != null) DebugLog.w(TAG, "система закрыла звонок")
        flow = null
        release()
        AlarmRing.now.value = null
        super.onDestroy()
    }

    private inline fun guarded(what: String, block: () -> Unit) {
        try { block() } catch (t: Throwable) { DebugLog.e(TAG, "$what: сбой", t) }
    }

    /** An alarm at no volume is a silent alarm: it is raised to the half and put back after the ring. */
    private fun raiseVolume() {
        val now = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        DebugLog.i(TAG, "громкость будильника $now из $max · «Не беспокоить»: ${getSystemService(NotificationManager::class.java).currentInterruptionFilter}")
        if (now > 0) return
        volumeBefore = now
        audio.setStreamVolume(AudioManager.STREAM_ALARM, (max + 1) / 2, 0)
    }

    private fun requestFocus() {
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            // another app may take the sound: the alarm goes on
            .setOnAudioFocusChangeListener { DebugLog.i(TAG, "чужой звук ($it) — звонок продолжается") }
            .build().also(audio::requestAudioFocus)
    }

    private fun dropFocus() { focus?.let(audio::abandonAudioFocusRequest); focus = null }

    @Suppress("DEPRECATION")
    private fun holdAwake() {
        val w = wake ?: getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "smradio:alarm").also { it.setReferenceCounted(false); wake = it }
        w.acquire(3 * 60_000L)
        if (wifi == null) wifi = applicationContext.getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "smradio:alarm").also { it.setReferenceCounted(false); it.acquire() }
    }

    private fun front(a: Alarm, rings: Boolean) {
        guarded("уведомление") { ServiceCompat.startForeground(this, 7401, notification(a, rings), if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0) }
    }

    private fun notification(a: Alarm, rings: Boolean): Notification {
        channel(this)
        val screen = PendingIntent.getActivity(this, 7401, Intent(this, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        fun action(what: String, n: Int) = PendingIntent.getService(this, n, Intent(this, AlarmService::class.java).setAction(what), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_boombox)
            .setContentTitle(getString(R.string.alarm_ringing, "%02d:%02d".format(a.hour, a.minute)))
            .setContentText(a.stationName)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setContentIntent(screen)
            // over a screen of the app the ring opens by itself: the notification does not cover it
            .apply { if (rings && !app.seen) setFullScreenIntent(screen, true) else setSilent(true) }
            .addAction(0, getString(R.string.alarm_snooze), action(SNOOZE, 7402))
            .addAction(0, getString(R.string.alarm_off), action(STOP, 7403))
            .build()
    }

    companion object {
        private const val TAG = AlarmStore.TAG
        private const val MAIN = "alarm"
        const val CHANNEL = "alarm"
        private const val RING = "app.smradio.ALARM_RING"
        const val STOP = "app.smradio.ALARM_STOP"
        const val SNOOZE = "app.smradio.ALARM_SNOOZE"
        const val LISTEN = "app.smradio.ALARM_LISTEN"
        private const val TEST = "test"

        /** Heads-up and over the lock screen, itself without a sound: the ring is played by the service. */
        fun channel(context: Context) = context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.alarm_channel), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); setBypassDnd(true); lockscreenVisibility = Notification.VISIBILITY_PUBLIC },
        )

        fun ring(context: Context, id: String, test: Boolean = false) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, AlarmService::class.java).setAction(RING).putExtra(AlarmReceiver.ID, id).putExtra(TEST, test))
            } catch (t: Throwable) {
                DebugLog.e(TAG, "звонок не запустился", t)
            }
        }

        fun tell(context: Context, what: String) { runCatching { context.startService(Intent(context, AlarmService::class.java).setAction(what)) }.onFailure { DebugLog.e(TAG, "команда $what не дошла", it) } }
    }
}
