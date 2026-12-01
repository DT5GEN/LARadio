package app.smradio.playback.rec

import app.smradio.R
import app.smradio.debug.DebugLog
import app.smradio.text.UiText
import app.smradio.text.resolve

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.ByteArrayOutputStream
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.min

/** What the UI shows about recording. */
data class RecState(
    val recording: Boolean = false,
    val title: String? = null,
    val seconds: Int = 0,
    /** A recordable stream (MP3/AAC/OGG over HTTP) is currently flowing. */
    val canRecord: Boolean = false,
    /** Short result text ("Сохранено: ...") shown for a few seconds. */
    val message: UiText? = null,
    /** "whole song" mode: REC is armed and waits for the next song to start */
    val armed: Boolean = false,
    /** title of a song that is being finished in the background after the listener switched away */
    val background: String? = null,
    /** that background recording belongs to the station playing now: REC stops it */
    val backgroundHere: Boolean = false,
)

/** The ICY title the listener hears now and the time since that song began (null: it began before we connected). */
data class SongClock(val title: String, val positionMs: Long?)

/** Which station the song comes from (becomes the tags used for filtering recordings). */
/** [continuous] = "record the air": no song detection, runs until STOP (max 3 h). */
data class RecMeta(
    val stationId: String?,
    val stationName: String?,
    val genres: List<String>,
    val continuous: Boolean = false,
    /** only whole songs: if the current one did not start in our buffer, wait for the next one */
    val wholeOnly: Boolean = false,
)

/**
 * "Record this song" (docs/CONCEPT.md 5.9a).
 *
 * [Tap] sits between OkHttp and ExoPlayer ([IcyTeeDataSource]) and sees the raw stream bytes. It strips the ICY
 * metadata blocks (StreamTitle) out of an audio-only copy that goes into a rolling buffer of the last
 * [BUFFER_MS] milliseconds, together with "track changed here" markers. REC saves the song that is being heard,
 * from its beginning when it is still inside the buffer, as raw MP3/AAC/OGG (no re-encoding) into Music/SantaMonicaRadio.
 * Everything here is best-effort: any failure is swallowed so that playback is never affected.
 */
@UnstableApi
class TrackRecorder(
    private val context: Context,
    private val store: RecordingStore,
    private val http: OkHttpClient,
) {

    private enum class Fmt(val ext: String, val mime: String) {
        MP3("mp3", "audio/mpeg"), AAC("aac", "audio/aac"), OGG("ogg", "audio/ogg")
    }

    private class Chunk(val data: ByteArray, val startAbs: Long, val timeMs: Long) { var len = 0 }
    private class Marker(val absPos: Long, val title: String, val fromStart: Boolean, val music: Boolean)

    private inner class Active(
        val out: OutputStream,
        val title: String?,
        val partial: Boolean,
        val kind: RecPress.Kind,
        val startedAt: Long,
        val meta: RecMeta?,
        /** returns (file name, uri) when kept */
        val close: (keep: Boolean) -> Pair<String, String>?,
        val ext: String,
        /** the ICY title heard when the recording started (the file title can be "Запись с 21:05") */
        val song: String? = title,
    ) {
        var bytes = 0L
        /** bytes dropped in front of the first whole audio frame */
        var skipped = 0
        private var synced = false
        private val pending = ByteArrayOutputStream()

        /** The first bytes are held back until a clean frame start is found, so the file begins with a whole frame. */
        fun write(b: ByteArray, off: Int, n: Int) {
            if (synced) { out.write(b, off, n); bytes += n; return }
            pending.write(b, off, n)
            val buf = pending.toByteArray()
            val at = FrameSync.find(ext, buf, buf.size)
            if (at >= 0) release(buf, at)
            else if (buf.size >= FrameSync.GIVE_UP) release(buf, 0)
        }

        private fun release(buf: ByteArray, at: Int) {
            synced = true
            skipped = at
            out.write(buf, at, buf.size - at)
            bytes += buf.size - at
            pending.reset()
        }

        /** Called before closing: whatever is still held back goes to the file as it is. */
        fun flushPending() {
            if (synced) return
            val buf = pending.toByteArray()
            val at = FrameSync.find(ext, buf, buf.size)
            release(buf, if (at > 0) at else 0)
        }
    }

    val state: StateFlow<RecState> get() = _state
    private val _state = MutableStateFlow(RecState())

    /** Seconds of audio the player has buffered ahead (set by PlaybackService every second). */
    @Volatile var aheadMs: Long = 0

    val tap = Tap()

    private val lock = Any()
    private val io = Executors.newSingleThreadExecutor()
    private val verifyExec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private val chunks = ArrayDeque<Chunk>()
    private val markers = ArrayDeque<Marker>()
    private var totalAbs = 0L
    private var fmt: Fmt? = null
    private var metaint = 0
    private var icyBitrate = 0
    private var icyName: String? = null
    private var currentTitle: String? = null
    private var currentRaw: String? = null
    private var hlsMode = false
    private var sawTitle = false
    private var active: Active? = null
    private var message: UiText? = null
    private var armed: RecMeta? = null
    private var armedAt = 0L
    /** when the user was told "this looks like a jingle"; a second press soon after records anyway */
    private var jingleWarnedAt = 0L
    private var lastPublish = 0L
    /** the stream that is being tapped now (non-HLS), reopened by [Background] after a switch */
    private var streamUrl: String? = null
    private var background: Background? = null
    /** the station the player is on, to tell whether the background recording is of this station */
    private var currentStation: String? = null
    private val backgroundExec = Executors.newSingleThreadExecutor()

    // ICY parser state
    private var phase = 0 // 0 audio, 1 length byte, 2 metadata
    private var audioLeft = 0
    private var metaLeft = 0
    private val metaBuf = ByteArrayOutputStream()

    // ------------------------------------------------------------------ public API

    fun toggle(meta: RecMeta?) {
        io.execute {
            try {
                synchronized(lock) {
                    when {
                        active != null -> finish()
                        RecPress.stopsBackground(meta?.stationId ?: currentStation, background?.a?.meta?.stationId, recordingHere = false) -> {
                            DebugLog.i("REC", "REC на станции фоновой записи: останавливаю «${background?.a?.title}»")
                            stopBackgroundLocked()
                        }
                        armed != null -> {
                            // a second press while waiting means "record right now"
                            armed = null
                            DebugLog.i("REC", "повторное нажатие при ожидании: пишу с текущего момента")
                            begin(meta?.copy(wholeOnly = false), confirmed = true)
                        }
                        else -> {
                            val now = SystemClock.elapsedRealtime()
                            begin(meta, confirmed = jingleWarnedAt > 0 && now - jingleWarnedAt <= RecPress.CONFIRM_MS)
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "toggle failed", t)
            }
        }
    }

    /** Stop the song that is finishing in the background and save it up to this moment. */
    fun stopBackground() {
        io.execute { synchronized(lock) { stopBackgroundLocked() } }
    }

    private fun stopBackgroundLocked() {
        val b = background ?: return
        b.stopRequested = true
        publish(force = true)
    }

    /** For the lyrics screen: the song at the listening position and how far into it the listener is. */
    fun songClock(): SongClock? {
        synchronized(lock) {
            val first = chunks.firstOrNull() ?: return null
            val playAbs = (totalAbs - (aheadMs / 1000.0 * bytesPerSec()).toLong()).coerceIn(first.startAbs, totalAbs)
            val cur = markers.lastOrNull { it.absPos <= playAbs } ?: return null
            val pos = if (cur.music && cur.fromStart) ((playAbs - cur.absPos) * 1000 / bytesPerSec()).toLong() else null
            return SongClock(cur.title, pos)
        }
    }

    /** Cancel the "wait for the next song" state without recording. */
    fun disarm() {
        io.execute {
            synchronized(lock) {
                if (armed != null) { armed = null; say(UiText.res(R.string.rec_arm_cancelled)); publish(force = true) }
            }
        }
    }

    private fun buzz(ms: Long) {
        try {
            val v = context.getSystemService(android.os.Vibrator::class.java) ?: return
            v.vibrate(android.os.VibrationEffect.createOneShot(ms, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Throwable) {
        }
    }

    /** The user switched station: forget the buffer, save whatever is being recorded. */
    fun onStationChanged(newStationId: String? = null) {
        try {
            synchronized(lock) {
                // same station (re-issued play command, quality swap, reconnect): keep recording and the buffer
                val a = active
                if (newStationId != null) currentStation = newStationId
                if (a != null && newStationId != null && a.meta?.stationId == newStationId) return
                if (a != null) handOver(a)
                armed = null
                chunks.clear()
                markers.clear()
                currentTitle = null
                currentRaw = null
                hlsMode = false
                sawTitle = false
                publish(force = true)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "onStationChanged failed", t)
        }
    }

    // ------------------------------------------------------------------ tap (loader thread)

    inner class Tap {
        fun onOpen(headers: Map<String, List<String>>, url: String) = guard {
            synchronized(lock) {
                // reconnect of the same live stream: keep recording, a short gap in MP3/AAC is harmless
                fun h(name: String) = headers.entries.firstOrNull { it.key.equals(name, true) }?.value?.firstOrNull()
                val ct = (h("content-type") ?: "").lowercase()
                // HLS: a manifest plus many short segments through the same data source; not supported yet
                if (hlsMode || ct.contains("mpegurl") || url.substringBefore('?').lowercase().endsWith(".m3u8")) {
                    if (!hlsMode) {
                        hlsMode = true
                        if (active != null) finish()
                        chunks.clear(); markers.clear(); fmt = null
                        publish(force = true)
                    }
                    return@synchronized
                }
                fmt = when {
                    ct.contains("mpeg") || ct.contains("mp3") -> Fmt.MP3
                    ct.contains("aac") -> Fmt.AAC
                    ct.contains("ogg") -> Fmt.OGG
                    else -> null // playlists, HLS manifests, video segments...
                }
                if (fmt != null) streamUrl = url
                metaint = h("icy-metaint")?.toIntOrNull() ?: 0
                icyBitrate = h("icy-br")?.substringBefore(',')?.trim()?.toIntOrNull() ?: 0
                icyName = h("icy-name")?.trim()?.takeIf { it.isNotEmpty() }
                phase = 0
                audioLeft = metaint
                metaBuf.reset()
                publish(force = true)
            }
        }

        fun onBytes(b: ByteArray, off: Int, n: Int) = guard {
            if (fmt == null) return@guard
            synchronized(lock) { consume(b, off, n) }
        }

        private inline fun guard(block: () -> Unit) {
            try { block() } catch (t: Throwable) { Log.w(TAG, "tap error", t) }
        }
    }

    // ------------------------------------------------------------------ stream parsing (under lock)

    private fun consume(b: ByteArray, off: Int, n: Int) {
        var i = off
        val end = off + n
        while (i < end) {
            if (metaint <= 0) {
                appendAudio(b, i, end - i)
                break
            }
            when (phase) {
                0 -> {
                    val take = min(end - i, audioLeft)
                    appendAudio(b, i, take)
                    i += take
                    audioLeft -= take
                    if (audioLeft == 0) phase = 1
                }
                1 -> {
                    metaLeft = (b[i].toInt() and 0xFF) * 16
                    i++
                    if (metaLeft == 0) { phase = 0; audioLeft = metaint } else { phase = 2; metaBuf.reset() }
                }
                else -> {
                    val take = min(end - i, metaLeft)
                    metaBuf.write(b, i, take)
                    i += take
                    metaLeft -= take
                    if (metaLeft == 0) {
                        onMetadata(metaBuf.toByteArray())
                        phase = 0
                        audioLeft = metaint
                    }
                }
            }
        }
        publish(force = false)
    }

    private fun onMetadata(raw: ByteArray) {
        val title = IcyMetadata.streamTitle(raw)
        if (title.isNullOrEmpty() || title == currentRaw) return
        currentRaw = title
        val parsed = IcyMetadata.classify(title, icyName)
        val music = parsed.music
        val shown = app.smradio.decodeEntities(parsed.text)
        currentTitle = if (music && shown.isNotEmpty()) shown else null
        // the first title of a connection is "whatever is playing now": it is not a real song start
        DebugLog.i("REC", "метка эфира: «$shown» · песня=$music · с начала=$sawTitle · ждём=${armed != null} · пишем=${active != null} · исходное: ${title.take(80)}")
        markers.addLast(Marker(totalAbs, shown, fromStart = sawTitle, music = music))
        sawTitle = true
        val m = markers.last()
        active?.let { if (RecPress.stopsAt(it.kind, RecPress.Mark(m.music, m.fromStart))) finish() }
        if (armed != null && active == null && m.music && m.fromStart && shown.isNotEmpty()) startArmed(m)
    }

    /** The awaited song begins right now: its first byte is the next one we receive. */
    private fun startArmed(m: Marker) {
        val meta = armed ?: return
        armed = null
        val f = fmt ?: return say(UiText.res(R.string.rec_format_unsupported))
        val sink = openSink(m.title, meta.stationName ?: icyName, f) ?: return say(UiText.res(R.string.rec_file_failed))
        active = Active(sink.first, m.title, partial = false, kind = RecPress.Kind.SONG, startedAt = SystemClock.elapsedRealtime(), meta = meta, close = sink.second, ext = f.ext)
        buzz(150)
        say(UiText.res(R.string.rec_started, m.title))
        publish(force = true)
    }

    private fun appendAudio(b: ByteArray, off: Int, n: Int) {
        if (n <= 0) return
        val now = SystemClock.elapsedRealtime()
        var o = off
        var left = n
        while (left > 0) {
            var c = chunks.lastOrNull()
            if (c == null || c.len == c.data.size) {
                c = Chunk(ByteArray(CHUNK), totalAbs, now)
                chunks.addLast(c)
            }
            val take = min(left, c.data.size - c.len)
            System.arraycopy(b, o, c.data, c.len, take)
            c.len += take
            o += take
            left -= take
            totalAbs += take
        }
        active?.let {
            try { it.write(b, off, n) } catch (e: Exception) { Log.w(TAG, "write failed", e); finish() }
        }
        active?.let {
            if (now - it.startedAt > RecPress.maxMs(it.kind)) {
                DebugLog.i("REC", "предел длительности записи (${RecPress.maxMs(it.kind) / 60_000} мин)")
                finish()
            }
        }
        if (armed != null && now - armedAt > ARM_TIMEOUT_MS) { armed = null; say(UiText.res(R.string.rec_arm_timeout)) }
        // prune by age and size
        while (chunks.size > 1 && (now - chunks.first().timeMs > BUFFER_MS || totalAbs - chunks.first().startAbs > MAX_BYTES)) {
            chunks.removeFirst()
        }
        val start = chunks.firstOrNull()?.startAbs ?: totalAbs
        while (markers.size >= 2 && markers[1].absPos <= start) markers.removeFirst()
    }

    // ------------------------------------------------------------------ recording (under lock)

    private fun bytesPerSec(): Double {
        val now = SystemClock.elapsedRealtime()
        for (c in chunks.reversed()) {
            if (now - c.timeMs >= 30_000) return (totalAbs - c.startAbs) / ((now - c.timeMs) / 1000.0)
        }
        return if (icyBitrate > 0) icyBitrate * 125.0 else 16_000.0
    }

    private fun begin(meta: RecMeta?, confirmed: Boolean = false) {
        val station = meta?.stationName ?: icyName
        val cont = meta?.continuous == true
        val bufferStart = chunks.firstOrNull()?.startAbs ?: totalAbs
        // where the listener is: what we received minus what the player still holds in its buffer
        val playAbs = (totalAbs - (aheadMs / 1000.0 * bytesPerSec()).toLong()).coerceIn(bufferStart, totalAbs)
        var cur = if (cont) null else markers.lastOrNull { it.absPos <= playAbs }
        var next = if (cont) null else markers.firstOrNull { it.absPos > playAbs }
        val decision = RecPress.decide(
            RecPress.Input(
                hls = hlsMode,
                formatSupported = fmt != null,
                hasAudio = chunks.isNotEmpty(),
                continuous = cont,
                wholeOnly = meta?.wholeOnly == true,
                titles = metaint > 0 && markers.isNotEmpty(),
                current = cur?.let { RecPress.Mark(it.music, it.fromStart) },
                confirmed = confirmed,
                upcoming = next?.let { RecPress.Mark(it.music, it.fromStart) },
            )
        )
        val f = fmt
        when (decision) {
            RecPress.Decision.HLS -> return say(UiText.res(R.string.rec_hls))
            RecPress.Decision.UNSUPPORTED -> return say(UiText.res(R.string.rec_station_format_unsupported))
            RecPress.Decision.NOT_READY -> return say(UiText.res(R.string.rec_not_ready))
            RecPress.Decision.ARM -> {
                DebugLog.i("REC", "взвод: текущая песня ${cur?.title ?: "—"} (песня=${cur?.music}, с начала=${cur?.fromStart}), меток ${markers.size}")
                armed = meta
                armedAt = SystemClock.elapsedRealtime()
                say(
                    if (cur?.music == false) UiText.res(R.string.rec_arm_after_jingle)
                    else UiText.res(R.string.rec_arm_song_started)
                )
                publish(force = true)
                return
            }
            RecPress.Decision.CONFIRM_JINGLE -> {
                jingleWarnedAt = SystemClock.elapsedRealtime()
                DebugLog.i("REC", "метка «${cur?.title}» считается не песней — жду подтверждения")
                return say(UiText.res(R.string.rec_confirm_jingle))
            }
            RecPress.Decision.FORCE -> {
                jingleWarnedAt = 0
                if (f != null) startForced(meta, station, f, playAbs, cur)
                return
            }
            RecPress.Decision.RECORD_UPCOMING -> {
                if (f == null) return
                DebugLog.i("REC", "следующая песня уже в буфере: ${next?.title} — пишу её с начала")
                val from = next?.absPos ?: playAbs
                cur = next
                next = markers.firstOrNull { it.absPos > from }
            }
            RecPress.Decision.RECORD -> if (f == null) return
        }
        val startAbs = (cur?.absPos ?: playAbs).coerceAtLeast(bufferStart)
        val title = if (cont) context.getString(R.string.rec_title_air, clockNow()) else cur?.title ?: currentTitle
        val partial = !cont && (cur == null || !cur.fromStart)
        val endAbs = if (cur != null && next != null) next.absPos else null
        if (cont) say(UiText.res(R.string.rec_air_running))

        val sink = openSink(title, station, f) ?: return say(UiText.res(R.string.rec_file_failed))
        val a = Active(sink.first, title, partial,
            kind = when {
                cont -> RecPress.Kind.AIR
                cur != null -> RecPress.Kind.SONG
                else -> RecPress.Kind.UNTIL_NEXT_SONG
            }, startedAt = SystemClock.elapsedRealtime(), meta = meta, close = sink.second, ext = f.ext)
        backfill(a, startAbs, endAbs ?: totalAbs)
        active = a
        if (endAbs != null) finish() else publish(force = true)
    }

    /** The user hears a song the metadata calls a jingle: record from the listening position until STOP. */
    private fun startForced(meta: RecMeta?, station: String?, f: Fmt, playAbs: Long, cur: Marker?) {
        DebugLog.i("REC", "запись по решению пользователя: метка «${cur?.title}» считалась не песней")
        val title = context.getString(R.string.rec_title_from, clockNow())
        val sink = openSink(title, station, f) ?: return say(UiText.res(R.string.rec_file_failed))
        val a = Active(sink.first, title, partial = true, kind = RecPress.Kind.UNTIL_NEXT_SONG, startedAt = SystemClock.elapsedRealtime(), meta = meta, close = sink.second, ext = f.ext, song = cur?.title)
        backfill(a, playAbs, totalAbs)
        active = a
        say(UiText.res(R.string.rec_forced))
        publish(force = true)
    }

    /** Copies [startAbs, stop) of the rolling buffer into the new file. */
    private fun backfill(a: Active, startAbs: Long, stop: Long) {
        for (c in chunks) {
            val cEnd = c.startAbs + c.len
            if (cEnd <= startAbs || c.startAbs >= stop) continue
            val from = (maxOf(startAbs, c.startAbs) - c.startAbs).toInt()
            val to = (minOf(stop, cEnd) - c.startAbs).toInt()
            a.write(c.data, from, to - from)
        }
    }

    private fun clockNow(): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

    /**
     * The listener switched away while recording (another station or a saved recording). The song is finished on a
     * connection of its own, so it does not end in the middle; at most one such recording runs at a time.
     */
    private fun handOver(a: Active) {
        val budget = RecPress.afterSwitch(a.kind, background != null, SystemClock.elapsedRealtime() - a.startedAt)
        val url = streamUrl
        if (budget == null || url == null || hlsMode) {
            if (budget == null && background != null) say(UiText.res(R.string.rec_background_busy))
            finish()
            return
        }
        active = null
        val b = Background(a, url, SystemClock.elapsedRealtime() + budget)
        background = b
        DebugLog.i("REC", "переключение станции: «${a.title}» дописывается в фоне (не дольше ${budget / 60_000} мин) · $url")
        backgroundExec.execute(b)
        publish(force = true)
    }

    /** Reads the old station on its own connection and keeps writing [a] until the song ends or [deadline]. */
    private inner class Background(val a: Active, private val url: String, private val deadline: Long) : Runnable {
        /** set by the user (stop button, or REC back on this station); checked after every read */
        @Volatile var stopRequested = false

        override fun run() {
            var reason = "песня закончилась"
            try {
                val request = Request.Builder().url(url)
                    .header("Icy-MetaData", "1")
                    .header("User-Agent", app.smradio.AppContainer.USER_AGENT)
                    .build()
                http.newCall(request).execute().use { resp ->
                    val body = resp.body
                    if (!resp.isSuccessful || body == null) { reason = "станция ответила ${resp.code}"; return@use }
                    reason = pump(body.byteStream(), resp.header("icy-metaint")?.toIntOrNull() ?: 0, resp.header("icy-name"))
                }
            } catch (t: Throwable) {
                reason = "обрыв: ${t.message ?: t.javaClass.simpleName}"
            }
            synchronized(lock) {
                DebugLog.i("REC", "фоновая запись «${a.title ?: "без названия"}» завершена: $reason")
                if (background === this) background = null
                save(a)
            }
        }

        /** Copies audio into the file, skipping ICY metadata; returns why it stopped. */
        private fun pump(input: java.io.InputStream, metaint: Int, stationName: String?): String {
            val buf = ByteArray(16 * 1024)
            val seam = ByteArrayOutputStream()
            var joined = false
            var audioLeft = if (metaint > 0) metaint else Int.MAX_VALUE
            var first = true
            var lastRaw: String? = null
            while (true) {
                if (stopRequested) return "остановлено пользователем"
                if (SystemClock.elapsedRealtime() > deadline) return "предел длительности"
                val n = input.read(buf)
                if (n < 0) return "поток закончился"
                var i = 0
                while (i < n) {
                    if (audioLeft > 0) {
                        val take = min(n - i, audioLeft)
                        if (joined) {
                            a.write(buf, i, take)
                        } else {
                            // the new connection does not start on a frame boundary: join at the first whole frame
                            seam.write(buf, i, take)
                            val bytes = seam.toByteArray()
                            val at = FrameSync.find(a.ext, bytes, bytes.size)
                            if (at >= 0 || bytes.size >= FrameSync.GIVE_UP) {
                                val from = at.coerceAtLeast(0)
                                a.write(bytes, from, bytes.size - from)
                                joined = true
                            }
                        }
                        i += take
                        if (metaint > 0) audioLeft -= take
                    } else {
                        val len = (buf[i].toInt() and 0xFF) * 16
                        i++
                        val meta = ByteArray(len)
                        var got = 0
                        while (got < len) {
                            val fromBuf = min(len - got, n - i)
                            if (fromBuf > 0) { System.arraycopy(buf, i, meta, got, fromBuf); got += fromBuf; i += fromBuf }
                            else { val r = input.read(meta, got, len - got); if (r < 0) return "поток закончился"; got += r }
                        }
                        audioLeft = metaint
                        val raw = if (len > 0) IcyMetadata.streamTitle(meta) else null
                        if (raw != null && raw != lastRaw) {
                            lastRaw = raw
                            val t = IcyMetadata.classify(raw, stationName)
                            val same = app.smradio.decodeEntities(t.text) == a.song
                            if (RecPress.backgroundStops(a.kind, t.music, first, same)) return "новая метка эфира: «${t.text}»"
                            first = false
                        }
                    }
                }
            }
        }
    }

    private fun finish() {
        val a = active ?: return
        active = null
        save(a)
    }

    /** Closes [a]'s file, indexes and verifies it. Under [lock]. */
    private fun save(a: Active) {
        try { a.flushPending() } catch (t: Throwable) { DebugLog.e("REC", "запись хвоста не удалась", t) }
        val tooShort = a.bytes < MIN_BYTES
        val saved = try { a.close(!tooShort) } catch (t: Throwable) { DebugLog.e("REC", "закрытие файла не удалось", t); null }
        val name = saved?.first
        DebugLog.i("REC", "файл закрыт: записано ${a.bytes / 1024} КБ, обрезано до начала кадра ${a.skipped} Б, формат .${a.ext}, сохранён=${saved != null}")
        if (saved != null) {
            val t = a.title ?: name!!.substringBeforeLast('.')
            val hasArtist = a.title != null && a.title.contains(" - ")
            val recId = "r" + System.currentTimeMillis()
            try {
                store.add(
                    Recording(
                        id = recId,
                        uri = saved.second,
                        fileName = saved.first,
                        title = if (hasArtist) t.substringAfter(" - ") else t,
                        artist = if (hasArtist) t.substringBefore(" - ") else null,
                        stationId = a.meta?.stationId,
                        stationName = a.meta?.stationName ?: icyName ?: "",
                        genres = a.meta?.genres ?: emptyList(),
                        timeMs = System.currentTimeMillis(),
                        sizeBytes = a.bytes,
                        durationSec = (a.bytes / bytesPerSec()).toInt(),
                        partial = a.partial,
                        kind = if (a.meta?.continuous == true) "show" else "song",
                    )
                )
            } catch (e: Throwable) { Log.w(TAG, "index failed", e) }
            // look at the file as a player would; off the lock so the stream is never held up
            val uri = saved.second
            verifyExec.execute {
                val r = RecVerify.probe(context, uri)
                if (r.ok) {
                    DebugLog.i("REC", "проверка файла ✓ $name · ${r.describe()}")
                    store.update(recId) { it.copy(sizeBytes = r.diskBytes, durationSec = (r.durationMs / 1000).toInt(), broken = false) }
                } else {
                    DebugLog.e("REC", "проверка файла ✗ $name · ${r.describe()}")
                    store.update(recId) { it.copy(broken = true) }
                    synchronized(lock) { say(UiText.res(R.string.rec_unreadable)) }
                }
            }
        }
        if (!tooShort && name != null) buzz(60)
        say(
            when {
                tooShort -> UiText.res(R.string.rec_too_short)
                name == null -> UiText.res(R.string.rec_save_failed)
                a.partial -> UiText.res(R.string.rec_saved_partial, name)
                else -> UiText.res(R.string.rec_saved, name)
            }
        )
    }

    private fun say(text: UiText) {
        DebugLog.i("REC", text.resolve(context))
        message = text
        publish(force = true)
        main.postDelayed({ if (message == text) { message = null; publish(force = true) } }, 8_000)
    }

    private fun publish(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastPublish < 1_000) return
        lastPublish = now
        val a = active
        _state.value = RecState(
            recording = a != null,
            title = a?.title ?: currentTitle,
            seconds = if (a != null) ((now - a.startedAt) / 1000).toInt() else if (armed != null) ((now - armedAt) / 1000).toInt() else 0,
            canRecord = fmt != null && chunks.isNotEmpty(),
            message = message,
            armed = armed != null,
            background = background?.takeIf { !it.stopRequested }?.a?.title,
            backgroundHere = background?.let { !it.stopRequested && it.a.meta?.stationId != null && it.a.meta.stationId == currentStation } == true,
        )
    }

    // ------------------------------------------------------------------ output file

    private fun openSink(title: String?, station: String?, f: Fmt): Pair<OutputStream, (Boolean) -> Pair<String, String>?>? {
        val hasArtist = title != null && title.contains(" - ")
        val artist = if (hasArtist) title!!.substringBefore(" - ").takeIf { it.isNotEmpty() } else null
        val song = if (hasArtist) title!!.substringAfter(" - ") else title
        val base = RecSink.sanitize(title ?: "${station ?: "Radio"} ${SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(Date())}")
        return RecSink.open(context, base, song ?: base, artist, station, f.ext, f.mime, f == Fmt.MP3)
    }

    companion object {
        private const val TAG = "TrackRecorder"
        private const val CHUNK = 32 * 1024
        private const val BUFFER_MS = 15 * 60 * 1000L
        private const val ARM_TIMEOUT_MS = 15 * 60 * 1000L
        private const val MAX_BYTES = 40L * 1024 * 1024
        private const val MIN_BYTES = 150_000L
    }
}

/** Passes everything through unchanged and shows the raw bytes to [TrackRecorder.Tap]. */
@UnstableApi
class IcyTeeDataSource(private val upstream: DataSource, private val tap: TrackRecorder.Tap) : DataSource {
    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    private var opened = 0L
    private var bytesIn = 0L

    override fun open(dataSpec: DataSpec): Long {
        val url = dataSpec.uri.toString()
        val t0 = SystemClock.elapsedRealtime()
        DebugLog.i("Stream", "подключение → $url")
        val length = try {
            upstream.open(dataSpec)
        } catch (e: Exception) {
            val cancelled = generateSequence<Throwable>(e) { it.cause }.any { it is java.io.InterruptedIOException || it is InterruptedException }
            if (cancelled) DebugLog.i("Stream", "подключение отменено (${SystemClock.elapsedRealtime() - t0} мс, смена станции) → $url")
            else DebugLog.e("Stream", "не удалось подключиться (${SystemClock.elapsedRealtime() - t0} мс) → $url", e)
            throw e
        }
        opened = SystemClock.elapsedRealtime()
        bytesIn = 0
        val h = upstream.responseHeaders
        fun hv(n: String) = h.entries.firstOrNull { it.key.equals(n, true) }?.value?.firstOrNull()
        DebugLog.i(
            "Stream",
            "соединено за ${opened - t0} мс · ${hv("content-type")} · icy-name=${hv("icy-name")} · icy-br=${hv("icy-br")} · metaint=${hv("icy-metaint")} · сервер=${hv("server")} → $url"
        )
        tap.onOpen(h, url)
        return length
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val n = upstream.read(buffer, offset, length)
        if (n > 0) { bytesIn += n; tap.onBytes(buffer, offset, n) }
        return n
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        if (opened != 0L) {
            val sec = (SystemClock.elapsedRealtime() - opened) / 1000.0
            DebugLog.i("Stream", "поток закрыт: получено ${bytesIn / 1024} КБ за ${"%.1f".format(sec)} с → ${upstream.uri}")
            opened = 0L
        }
        upstream.close()
    }
}
