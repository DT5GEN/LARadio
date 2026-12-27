package app.smradio.schedule

import app.smradio.text.Language
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.smradio.App
import app.smradio.AppContainer
import app.smradio.RadioActivity
import app.smradio.R
import app.smradio.debug.DebugLog
import app.smradio.playback.rec.HlsLiveReader
import app.smradio.playback.rec.HlsRoute
import app.smradio.playback.rec.HlsSegmentDemux
import app.smradio.playback.rec.RecSink
import app.smradio.playback.rec.Recording
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import okhttp3.Call
import okhttp3.Request

/**
 * Records a whole broadcast on schedule: opens the station stream itself (independent of the player),
 * writes the raw MP3/AAC/OGG bytes to Music/SantaMonicaRadio and adds the file to the recordings list.
 * Reconnects when the stream drops, until the planned end time.
 */
class ScheduledRecordingService : Service() {

    private class Sink(val out: OutputStream, val close: (Boolean) -> Pair<String, String>?, val ext: String)

    private class Job(val plan: RecPlan, val startMs: Long, val endMs: Long) {
        @Volatile var cancelled = false
        @Volatile var call: Call? = null
    }

    private val jobs = HashMap<String, Job>()
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // a foreground service must call startForeground() right away
        val n = notification(getString(R.string.sched_preparing))
        try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, n,
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
            )
        } catch (t: Throwable) {
            Log.w(TAG, "startForeground failed", t)
        }
        if (intent?.action == ACTION_STOP) {
            DebugLog.i("Schedule", "запись эфира остановлена пользователем")
            synchronized(jobs) { jobs.values.forEach { it.cancelled = true; it.call?.cancel() } }
            return START_NOT_STICKY
        }
        val container = (application as App).container
        val id = intent?.getStringExtra(Scheduler.EXTRA_ID)
        val plan = container.recording.schedule.items.value.find { it.id == id }
        val now = System.currentTimeMillis()
        val occ = plan?.nextStart(now)
        if (plan == null || !plan.enabled || occ == null || occ > now + 90_000) {
            DebugLog.w("Schedule", "запись не начата: " + when {
                plan == null -> "плана $id больше нет"
                !plan.enabled -> "план выключен"
                occ == null -> "время записи прошло"
                else -> "будильник раньше времени, ставлю снова"
            })
            if (plan != null) Scheduler.arm(this, plan) // woke up too early or stale: set the alarm again
            finishIfIdle()
            return START_NOT_STICKY
        }
        val existing = synchronized(jobs) { jobs[plan.id] }
        if (existing != null) { // alarm re-armed while this show is already being recorded
            Scheduler.arm(this, plan, existing.endMs)
            finishIfIdle()
            return START_NOT_STICKY
        }
        val end = occ + plan.durationMin * 60_000L
        val job = Job(plan, now, end)
        synchronized(jobs) { jobs[plan.id] = job }
        container.recording.runningShows.started(plan.id, plan.stationName, now, end)
        DebugLog.i("Schedule", "запись эфира началась: ${plan.stationName} до ${SimpleDateFormat("HH:mm", Locale.US).format(Date(end))}")
        acquireWakeLock(end - now + 120_000)
        // next occurrence (or forget a one-time plan) right away, so a crash cannot lose the repeat
        if (plan.repeat == Repeat.NONE) container.recording.schedule.remove(plan.id) else Scheduler.arm(this, plan, end)
        updateNotification()
        Thread({ run(container, job) }, "sched-rec-${plan.id}").start()
        return START_NOT_STICKY
    }

    private fun run(container: AppContainer, job: Job) {
        val plan = job.plan
        var sink: Sink? = null
        var bytes = 0L
        try {
            val station = container.network.catalog.current.stations.find { it.id == plan.stationId }
            val streams = station?.streams.orEmpty().sortedByDescending { it.bitrate ?: 0 }
            val buf = ByteArray(16 * 1024)
            var failures = 0
            var si = 0
            var lastReport = 0L
            fun running() = !job.cancelled && System.currentTimeMillis() < job.endMs

            /** The file is opened on the first connection; a reconnection must bring the same format. */
            fun sinkFor(ext: String, mime: String): Sink {
                val current = sink ?: run {
                    val label = SimpleDateFormat("d MMM HH:mm", Language.of(this).locale).format(Date(job.startMs))
                    val base = RecSink.sanitize("${plan.stationName} ${SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(Date(job.startMs))}")
                    val opened = RecSink.open(this, base, getString(R.string.sched_file_title, plan.stationName, label), null, plan.stationName, ext, mime, ext == "mp3")
                        ?: throw IllegalStateException("cannot create file")
                    Sink(opened.first, opened.second, ext).also { sink = it }
                }
                if (current.ext != ext) throw IOException("format changed")
                return current
            }

            fun wrote(n: Int) {
                bytes += n
                failures = 0
                val t = System.currentTimeMillis()
                if (t - lastReport > 5_000) { lastReport = t; container.recording.runningShows.progress(plan.id, bytes) }
            }

            if (streams.isEmpty()) DebugLog.e("Schedule", "${plan.stationName}: у станции нет потоков в каталоге")
            while (running() && streams.isNotEmpty() && failures < 40) {
                val stream = streams[si % streams.size]
                try {
                    if (stream.format == "hls" || HlsRoute.of("", stream.url, hls = false, icy = false) == HlsRoute.Kind.MANIFEST) {
                        // segments one after another, the playlist reloaded every few seconds (D-150)
                        DebugLog.i("Schedule", "${plan.stationName}: поток HLS · ${stream.url}")
                        HlsLiveReader(fetch = { url -> fetch(container, job, url) }).run(stream.url, ::running) { f, b, off, n ->
                            val file = if (f == HlsSegmentDemux.Format.AAC) sinkFor("aac", "audio/aac") else sinkFor("mp3", "audio/mpeg")
                            file.out.write(b, off, n)
                            wrote(n)
                        }
                    } else {
                        val req = Request.Builder().url(stream.url)
                            .header("User-Agent", AppContainer.USER_AGENT)
                            .header("Icy-MetaData", "0")
                            .build()
                        val call = container.network.http.newCall(req)
                        job.call = call
                        call.execute().use { resp ->
                            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                            DebugLog.i("Schedule", "${plan.stationName}: поток открыт · ${resp.header("Content-Type")} · ${stream.url}")
                            val ct = (resp.header("Content-Type") ?: "").lowercase()
                            val (ext, mime) = when {
                                ct.contains("mpeg") || ct.contains("mp3") -> "mp3" to "audio/mpeg"
                                ct.contains("aac") -> "aac" to "audio/aac"
                                ct.contains("ogg") -> "ogg" to "audio/ogg"
                                else -> throw IOException("unsupported stream: $ct")
                            }
                            val out = sinkFor(ext, mime).out
                            val src = (resp.body ?: throw IOException("empty response")).byteStream()
                            while (running()) {
                                val n = src.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                wrote(n)
                            }
                        }
                    }
                    if (running()) {
                        failures++ // the server closed the stream or the playlist ended: reconnect
                        Thread.sleep(1_000)
                    }
                } catch (e: IllegalStateException) {
                    throw e
                } catch (e: Exception) {
                    if (job.cancelled) break
                    failures++
                    si++
                    Log.w(TAG, "stream error: ${e.message}")
                    DebugLog.w("Schedule", "${plan.stationName}: ошибка потока (${failures}): ${e.message}")
                    Thread.sleep(minOf(2_000L * failures, 10_000L))
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "recording failed", t)
            DebugLog.e("Schedule", "запись эфира прервана: ${t.message}")
        }

        val seconds = ((System.currentTimeMillis() - job.startMs) / 1000).toInt()
        val saved = try { sink?.close?.invoke(bytes > MIN_BYTES) } catch (t: Throwable) { null }
        if (saved != null) {
            val label = SimpleDateFormat("d MMM HH:mm", Language.of(this).locale).format(Date(job.startMs))
            container.recording.store.add(
                Recording(
                    id = "s" + System.currentTimeMillis(),
                    uri = saved.second,
                    fileName = saved.first,
                    title = getString(R.string.sched_title, label),
                    artist = null,
                    stationId = plan.stationId,
                    stationName = plan.stationName,
                    genres = plan.genres,
                    timeMs = System.currentTimeMillis(),
                    sizeBytes = bytes,
                    durationSec = seconds,
                    partial = System.currentTimeMillis() < job.endMs - 60_000, // stopped before the planned end
                    kind = "show",
                )
            )
            notifyDone(getString(R.string.sched_done, plan.stationName), getString(R.string.sched_done_details, bytes / 1_000_000, seconds / 60))
            DebugLog.i("Schedule", "запись эфира сохранена: ${saved.first} · ${bytes / 1024} КБ · ${seconds / 60} мин")
        } else {
            notifyDone(getString(R.string.sched_failed), plan.stationName)
            DebugLog.e("Schedule", "запись эфира не сохранена: ${plan.stationName} · записано ${bytes / 1024} КБ")
        }
        synchronized(jobs) { jobs.remove(plan.id) }
        container.recording.runningShows.finished(plan.id)
        updateNotification()
        finishIfIdle()
    }

    /** One HLS playlist or segment; the call is kept on [job] so that STOP cancels it. */
    private fun fetch(container: AppContainer, job: Job, url: String): ByteArray {
        val req = Request.Builder().url(url).header("User-Agent", AppContainer.USER_AGENT).build()
        val call = container.network.http.newCall(req)
        job.call = call
        call.execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return (resp.body ?: throw IOException("empty response")).bytes()
        }
    }

    private fun finishIfIdle() {
        val idle = synchronized(jobs) { jobs.isEmpty() }
        if (idle) {
            wakeLock?.let { if (it.isHeld) it.release() }
            wakeLock = null
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun acquireWakeLock(timeoutMs: Long) {
        try {
            val pm = getSystemService(PowerManager::class.java)
            wakeLock?.let { if (it.isHeld) it.release() }
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "smradio:scheduled").apply { acquire(timeoutMs) }
        } catch (t: Throwable) {
            Log.w(TAG, "wakelock failed", t)
        }
    }

    private fun updateNotification() {
        val names = synchronized(jobs) { jobs.values.map { it.plan.stationName } }
        if (names.isEmpty()) return
        val text = getString(R.string.sched_running, names.joinToString(", "))
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(text))
    }

    private fun ensureChannel() {
        run {
            val nm = getSystemService(NotificationManager::class.java)
            // again each time: its name follows the language
            nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.sched_channel), NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun notification(text: String): Notification {
        ensureChannel()
        val open = PendingIntent.getActivity(this, 0, Intent(this, RadioActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, ScheduledRecordingService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_boombox)
            // the recording itself is the title: Samsung shows low-importance notifications folded to one line
            .setContentTitle(text)
            .setContentText("Santa Monica Radio")
            .setContentIntent(open)
            .addAction(0, getString(R.string.sched_stop), stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun notifyDone(title: String, text: String) {
        try {
            ensureChannel()
            val open = PendingIntent.getActivity(this, 0, Intent(this, RadioActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_boombox)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            getSystemService(NotificationManager::class.java).notify((System.currentTimeMillis() % 100000).toInt() + 100, n)
        } catch (t: Throwable) {
            DebugLog.w("Schedule", "уведомление о записи не показано: ${t.message}")
        }
    }

    override fun onDestroy() {
        synchronized(jobs) { jobs.values.forEach { it.cancelled = true; it.call?.cancel() } }
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "SchedRec"
        private const val CHANNEL = "schedule"
        private const val NOTIFICATION_ID = 7
        private const val ACTION_STOP = "app.smradio.action.STOP_SCHEDULED"
        private const val MIN_BYTES = 150_000L

        /** "■ СТОП" on the schedule screen: stop the running scheduled recordings, keeping what was recorded (D-135) */
        fun stopAll(context: android.content.Context) {
            try {
                context.startService(Intent(context, ScheduledRecordingService::class.java).setAction(ACTION_STOP))
            } catch (t: Throwable) {
                DebugLog.w("Schedule", "не удалось остановить запись эфира: ${t.message}")
            }
        }
    }
}
