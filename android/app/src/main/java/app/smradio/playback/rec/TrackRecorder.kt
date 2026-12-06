package app.smradio.playback.rec

import app.smradio.R
import app.smradio.debug.DebugLog
import app.smradio.text.UiText
import app.smradio.text.resolve

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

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
    /** how long the song [title] is (lyrics database), answered asynchronously; null = unknown (D-136) */
    private val songLength: (title: String, done: (Long?) -> Unit) -> Unit = { _, done -> done(null) },
    /** a song already among the recordings is being recorded again: the listener likes it (D-154) */
    private val likedAgain: (title: String) -> Unit = {},
) : SongRecorder {

    private enum class Fmt(val ext: String, val mime: String) {
        MP3("mp3", "audio/mpeg"), AAC("aac", "audio/aac"), OGG("ogg", "audio/ogg")
    }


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
        /** the song's length from the lyrics database: past it (and a margin) without a new title, the song is over */
        @Volatile var expectedMs: Long? = null
        private val gate = FrameGate(ext)
        /** bytes dropped in front of the first whole audio frame */
        val skipped: Int get() = gate.skipped

        /** The first bytes are held back until a clean frame start is found, so the file begins with a whole frame. */
        fun write(b: ByteArray, off: Int, n: Int) = gate.write(b, off, n, ::emit)

        /** Called before closing: whatever is still held back goes to the file as it is. */
        fun flushPending() = gate.flush(::emit)

        private fun emit(b: ByteArray, off: Int, n: Int) {
            out.write(b, off, n)
            bytes += n
        }
    }

    override val state: StateFlow<RecState> get() = _state
    private val _state = MutableStateFlow(RecState())

    /** Seconds of audio the player has buffered ahead (set by PlaybackService every second). */
    @Volatile var aheadMs: Long = 0

    val tap = Tap()

    private val lock = Any()
    private val io = Executors.newSingleThreadExecutor()
    private val verifyExec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** the last minutes of the station's audio with title marks ([StreamBuffer], plain Kotlin) */
    private val buf = StreamBuffer(CHUNK, BUFFER_MS, MAX_BYTES)
    private var fmt: Fmt? = null
    private var metaint = 0
    private var icyBitrate = 0
    private var icyName: String? = null
    private var currentTitle: String? = null
    private var currentRaw: String? = null
    /** the station plays over HLS: audio comes from segments ([HlsSegmentDemux]), titles from their ID3 tags */
    private var hlsMode = false
    /** HLS: a segment the player loads twice is recorded once */
    private val seenSegments = SeenSegments(SEGMENTS_REMEMBERED)
    /** HLS: the bitrate from AAC frame headers (segments arrive in bursts, not in real time) */
    private val hlsClock = AdtsClock()
    /** HLS: bumped when the station or its stream changes, so a segment still loading from before is ignored */
    private var hlsGeneration = 0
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

    /** ICY: audio and title blocks apart ([IcyDemux], plain Kotlin) */
    private val demux = IcyDemux(0)

    // ------------------------------------------------------------------ public API

    override fun toggle(meta: RecMeta?) {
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
    override fun stopBackground() {
        io.execute { synchronized(lock) { stopBackgroundLocked() } }
    }

    private fun stopBackgroundLocked() {
        val b = background ?: return
        b.stopRequested = true
        publish(force = true)
    }

    /** For the lyrics screen: the song at the listening position and how far into it the listener is. */
    override fun songClock(): SongClock? {
        synchronized(lock) {
            if (buf.isEmpty) return null
            val playAbs = (buf.total - (aheadMs / 1000.0 * bytesPerSec()).toLong()).coerceIn(buf.start, buf.total)
            val cur = buf.marks.lastOrNull { it.absPos <= playAbs } ?: return null
            val pos = if (cur.music && cur.fromStart) ((playAbs - cur.absPos) * 1000 / bytesPerSec()).toLong() else null
            return SongClock(cur.title, pos)
        }
    }

    /** Cancel the "wait for the next song" state without recording. */
    override fun disarm() {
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
                buf.clear()
                currentTitle = null
                currentRaw = null
                hlsMode = false
                hlsGeneration++
                seenSegments.clear()
                hlsClock.reset()
                sawTitle = false
                publish(force = true)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "onStationChanged failed", t)
        }
    }

    // ------------------------------------------------------------------ tap (loader thread)

    /**
     * Sees every connection the player opens ([IcyTeeDataSource]). HLS loads its playlist and segments on several
     * connections at once, so each connection gets its own [Connection] that knows what its bytes are.
     */
    inner class Tap {
        /** What one open connection carries; bytes and the close come from the loader thread of that connection. */
        abstract inner class Connection {
            open fun onBytes(b: ByteArray, off: Int, n: Int) = Unit
            open fun onClose() = Unit
        }

        /** a playlist, a repeated segment or a failure: nothing to record */
        private val nothing = object : Connection() {}

        /** [position]: where in the file the read starts (segments cut out of one file by byte ranges). */
        fun onOpen(headers: Map<String, List<String>>, url: String, position: Long = 0): Connection = try {
            synchronized(lock) {
                fun h(name: String) = headers.entries.firstOrNull { it.key.equals(name, true) }?.value?.firstOrNull()
                val ct = (h("content-type") ?: "").lowercase()
                val icy = headers.keys.any { it.startsWith("icy-", ignoreCase = true) }
                when (HlsRoute.of(ct, url, hlsMode, icy)) {
                    HlsRoute.Kind.MANIFEST -> { if (!hlsMode) startHls(); nothing }
                    HlsRoute.Kind.SEGMENT -> if (seenSegments.add("$url#$position")) Segment() else nothing
                    HlsRoute.Kind.STREAM -> openStream(h("icy-metaint"), h("icy-br"), h("icy-name"), ct, url)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "tap error", t)
            nothing
        }

        /** Icecast / Shoutcast: a reconnect of the same live stream keeps recording, a short gap is harmless. */
        private fun openStream(metaintHeader: String?, br: String?, name: String?, ct: String, url: String): Connection {
            if (hlsMode) {
                DebugLog.i("REC", "станция перешла с HLS на обычный поток")
                hlsMode = false
                if (active != null) finish()
                buf.clear()
            }
            fmt = when {
                ct.contains("mpeg") || ct.contains("mp3") -> Fmt.MP3
                ct.contains("aac") -> Fmt.AAC
                ct.contains("ogg") -> Fmt.OGG
                else -> null // playlists, video...
            }
            if (fmt != null) streamUrl = url
            metaint = metaintHeader?.toIntOrNull() ?: 0
            icyBitrate = br?.substringBefore(',')?.trim()?.toIntOrNull() ?: 0
            icyName = name?.trim()?.takeIf { it.isNotEmpty() }
            demux.reset(metaint)
            publish(force = true)
            return Stream()
        }

        private inner class Stream : Connection() {
            override fun onBytes(b: ByteArray, off: Int, n: Int) = guard {
                if (fmt == null) return@guard
                synchronized(lock) { consume(b, off, n) }
            }
        }

        /** A few seconds of an HLS station: audio into the buffer, ID3 titles as marks. */
        private inner class Segment : Connection() {
            private val segment = HlsSegmentDemux()
            private val generation = hlsGeneration
            /** the station changed while this segment was loading */
            private val stale get() = !hlsMode || generation != hlsGeneration

            override fun onBytes(b: ByteArray, off: Int, n: Int) = guard {
                synchronized(lock) {
                    if (stale) return@synchronized
                    segment.feed(b, off, n, { x, o, len -> hlsAudio(segment.format, x, o, len) }, ::onId3)
                    publish(force = false)
                }
            }

            override fun onClose() = guard { synchronized(lock) { if (!stale) segment.finish(::onId3) } }
        }

        private fun guard(block: () -> Unit) {
            try { block() } catch (t: Throwable) { Log.w(TAG, "tap error", t) }
        }
    }

    // ------------------------------------------------------------------ HLS (under lock)

    /** The station's playlist arrived: from now on its audio comes in segments. */
    private fun startHls() {
        DebugLog.i("REC", "станция вещает по HLS: запись из сегментов, названия из ID3")
        hlsMode = true
        hlsGeneration++
        if (active != null) finish()
        buf.clear()
        fmt = null
        metaint = 0
        icyBitrate = 0
        streamUrl = null
        icyName = null
        currentTitle = null
        currentRaw = null
        sawTitle = false
        seenSegments.clear()
        hlsClock.reset()
        publish(force = true)
    }

    private fun hlsAudio(format: HlsSegmentDemux.Format?, b: ByteArray, off: Int, n: Int) {
        val f = when (format) {
            HlsSegmentDemux.Format.AAC -> Fmt.AAC
            HlsSegmentDemux.Format.MP3 -> Fmt.MP3
            null -> return
        }
        if (fmt != f) {
            if (fmt != null) {
                // a quality switch to another codec: the buffer and the file cannot mix the two
                DebugLog.i("REC", "HLS: формат сменился ${fmt?.ext} → ${f.ext}")
                if (active != null) finish()
                buf.clear()
                hlsClock.reset()
            }
            fmt = f
        }
        if (f == Fmt.AAC) hlsClock.feed(b, off, n)
        appendAudio(b, off, n)
    }

    private fun onId3(frames: Map<String, String>) {
        IcyMetadata.id3Track(frames["TIT2"], frames["TPE1"])?.let(::onTitle)
    }

    // ------------------------------------------------------------------ stream parsing (under lock)

    private fun consume(b: ByteArray, off: Int, n: Int) {
        demux.feed(b, off, n, ::appendAudio) { raw -> onMetadata(raw); true }
        publish(force = false)
    }

    private fun onMetadata(raw: ByteArray) {
        IcyMetadata.streamTitle(raw)?.let(::onTitle)
    }

    /** A title from the station (ICY StreamTitle, or ID3 of an HLS segment): a mark in the buffer. */
    private fun onTitle(title: String) {
        if (title.isEmpty() || title == currentRaw) return
        currentRaw = title
        val parsed = IcyMetadata.classify(title, icyName)
        val music = parsed.music
        val shown = app.smradio.decodeEntities(parsed.text)
        currentTitle = if (music && shown.isNotEmpty()) shown else null
        // the first title of a connection is "whatever is playing now": it is not a real song start
        DebugLog.i("REC", "метка эфира: «$shown» · песня=$music · с начала=$sawTitle · ждём=${armed != null} · пишем=${active != null} · исходное: ${title.take(80)}")
        buf.mark(shown, fromStart = sawTitle, music = music)
        sawTitle = true
        val m = buf.marks.last()
        active?.let { if (RecPress.stopsAt(it.kind, RecPress.Mark(m.music, m.fromStart))) finish() }
        if (armed != null && active == null && m.music && m.fromStart && shown.isNotEmpty()) startArmed(m)
    }

    /** The awaited song begins right now: its first byte is the next one we receive. */
    private fun startArmed(m: StreamMark) {
        val meta = armed ?: return
        armed = null
        val f = fmt ?: return say(UiText.res(R.string.rec_format_unsupported))
        val sink = openSink(m.title, meta.stationName ?: icyName, f) ?: return say(UiText.res(R.string.rec_file_failed))
        active = Active(sink.first, m.title, partial = false, kind = RecPress.Kind.SONG, startedAt = SystemClock.elapsedRealtime(), meta = meta, close = sink.second, ext = f.ext)
        active?.let(::onSongStarted)
        buzz(150)
        say(UiText.res(R.string.rec_started, m.title))
        publish(force = true)
    }

    private fun appendAudio(b: ByteArray, off: Int, n: Int) {
        if (n <= 0) return
        val now = SystemClock.elapsedRealtime()
        buf.append(b, off, n, now)
        active?.let {
            try { it.write(b, off, n) } catch (e: Exception) { Log.w(TAG, "write failed", e); finish() }
        }
        active?.let {
            val audioMs = (it.bytes / bytesPerSec() * 1000).toLong()
            if (RecPress.overrun(it.kind, audioMs, it.expectedMs)) {
                DebugLog.i("REC", "песня уже дольше, чем в базе текстов (${(it.expectedMs ?: 0) / 1000} с), а новой метки нет — сохраняю «${it.title}»")
                finish()
            }
        }
        active?.let {
            if (now - it.startedAt > RecPress.maxMs(it.kind)) {
                DebugLog.i("REC", "предел длительности записи (${RecPress.maxMs(it.kind) / 60_000} мин)")
                finish()
            }
        }
        if (armed != null && now - armedAt > ARM_TIMEOUT_MS) { armed = null; say(UiText.res(R.string.rec_arm_timeout)) }
    }

    // ------------------------------------------------------------------ recording (under lock)

    private fun bytesPerSec(): Double =
        (if (hlsMode) hlsClock.bytesPerSec() else null)
            ?: buf.bytesPerSec(SystemClock.elapsedRealtime(), if (icyBitrate > 0) icyBitrate * 125.0 else 16_000.0)

    private fun begin(meta: RecMeta?, confirmed: Boolean = false) {
        val station = meta?.stationName ?: icyName
        val cont = meta?.continuous == true
        val bufferStart = buf.start
        // where the listener is: what we received minus what the player still holds in its buffer
        val playAbs = (buf.total - (aheadMs / 1000.0 * bytesPerSec()).toLong()).coerceIn(bufferStart, buf.total)
        var cur = if (cont) null else buf.marks.lastOrNull { it.absPos <= playAbs }
        var next = if (cont) null else buf.marks.firstOrNull { it.absPos > playAbs }
        val decision = RecPress.decide(
            RecPress.Input(
                formatSupported = fmt != null,
                hasAudio = !buf.isEmpty,
                continuous = cont,
                wholeOnly = meta?.wholeOnly == true,
                titles = (metaint > 0 || hlsMode) && buf.marks.isNotEmpty(),
                current = cur?.let { RecPress.Mark(it.music, it.fromStart) },
                confirmed = confirmed,
                upcoming = next?.let { RecPress.Mark(it.music, it.fromStart) },
            )
        )
        val f = fmt
        when (decision) {
            RecPress.Decision.UNSUPPORTED -> return say(UiText.res(R.string.rec_station_format_unsupported))
            RecPress.Decision.NOT_READY -> return say(UiText.res(R.string.rec_not_ready))
            RecPress.Decision.ARM -> {
                DebugLog.i("REC", "взвод: текущая песня ${cur?.title ?: "—"} (песня=${cur?.music}, с начала=${cur?.fromStart}), меток ${buf.marks.size}")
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
                next = buf.marks.firstOrNull { it.absPos > from }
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
        backfill(a, startAbs, endAbs ?: buf.total)
        active = a
        onSongStarted(a)
        if (endAbs != null) finish() else publish(force = true)
    }

    /** The user hears a song the metadata calls a jingle: record from the listening position until STOP. */
    private fun startForced(meta: RecMeta?, station: String?, f: Fmt, playAbs: Long, cur: StreamMark?) {
        DebugLog.i("REC", "запись по решению пользователя: метка «${cur?.title}» считалась не песней")
        val title = context.getString(R.string.rec_title_from, clockNow())
        val sink = openSink(title, station, f) ?: return say(UiText.res(R.string.rec_file_failed))
        val a = Active(sink.first, title, partial = true, kind = RecPress.Kind.UNTIL_NEXT_SONG, startedAt = SystemClock.elapsedRealtime(), meta = meta, close = sink.second, ext = f.ext, song = cur?.title)
        backfill(a, playAbs, buf.total)
        active = a
        say(UiText.res(R.string.rec_forced))
        publish(force = true)
    }

    /** A song recording has started: ask its length; a song recorded again keeps its text by itself (D-154). */
    private fun onSongStarted(a: Active) {
        askLength(a)
        val title = a.song ?: return
        if (a.kind == RecPress.Kind.SONG && store.hasSong(title)) {
            DebugLog.i("REC", "«$title» уже есть в записях — песню записывают снова, сохраняю её текст")
            try { likedAgain(title) } catch (t: Throwable) { Log.w(TAG, "liked again failed", t) }
        }
    }

    /** A song recording asks for the song's length, to end near it if the station sends no next title (D-136). */
    private fun askLength(a: Active) {
        val title = a.song ?: return
        if (a.kind != RecPress.Kind.SONG) return
        try {
            songLength(title) { ms ->
                if (ms == null) return@songLength
                synchronized(lock) {
                    if (active !== a) return@synchronized
                    a.expectedMs = ms
                    DebugLog.i("REC", "длина песни по базе текстов: ${ms / 60_000}:${"%02d".format(ms / 1000 % 60)} — без новой метки запись закончится около этого")
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "song length lookup failed", t)
        }
    }

    /** Copies [startAbs, stop) of the rolling buffer into the new file. */
    private fun backfill(a: Active, startAbs: Long, stop: Long) = buf.copy(startAbs, stop, a::write)

    /** The same song recorded before: only the most complete take stays, the listener is told which (D-154). */
    private fun keepBestTake(recId: String) {
        val deleted = try { store.keepBestTake(recId) } catch (t: Throwable) { Log.w(TAG, "best take failed", t); return }
        if (deleted.isEmpty()) return
        val newLost = deleted.any { it.id == recId }
        DebugLog.i("REC", "та же песня записана не раз — оставлена самая полная запись; удалено: " +
            deleted.joinToString { "${it.fileName} (${it.durationSec} с, ${it.sizeBytes / 1024} КБ)" })
        synchronized(lock) { say(UiText.res(if (newLost) R.string.rec_take_kept_old else R.string.rec_take_replaced)) }
    }

    private fun clockNow(): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

    /**
     * The listener switched away while recording (another station or a saved recording). The song is finished on a
     * connection of its own, so it does not end in the middle; at most one such recording runs at a time.
     */
    private fun handOver(a: Active) {
        val budget = RecPress.afterSwitch(a.kind, background != null, SystemClock.elapsedRealtime() - a.startedAt)
        val url = streamUrl
        // an HLS song is not finished on a connection of its own: that would need a second playlist reader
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

        /** Copies audio into the file, skipping ICY metadata ([IcyDemux]); returns why it stopped. */
        private fun pump(input: java.io.InputStream, metaint: Int, stationName: String?): String {
            val chunk = ByteArray(16 * 1024)
            // the new connection does not start on a frame boundary: join at the first whole frame
            val seam = FrameGate(a.ext)
            val icy = IcyDemux(metaint)
            var first = true
            var lastRaw: String? = null
            var stop: String? = null
            while (true) {
                if (stopRequested) return "остановлено пользователем"
                if (SystemClock.elapsedRealtime() > deadline) return "предел длительности"
                val n = input.read(chunk)
                if (n < 0) return "поток закончился"
                icy.feed(chunk, 0, n, { b, o, len -> seam.write(b, o, len, a::write) }) { meta ->
                    val raw = IcyMetadata.streamTitle(meta)
                    if (raw != null && raw != lastRaw) {
                        lastRaw = raw
                        val t = IcyMetadata.classify(raw, stationName)
                        val same = app.smradio.decodeEntities(t.text) == a.song
                        if (RecPress.backgroundStops(a.kind, t.music, first, same)) stop = "новая метка эфира: «${t.text}»"
                        first = false
                    }
                    stop == null
                }
                stop?.let { return it }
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
            val t = a.title ?: saved.first.substringBeforeLast('.')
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
                    keepBestTake(recId)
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
            canRecord = fmt != null && !buf.isEmpty,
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
        /** a minute and more of 6-second segments */
        private const val SEGMENTS_REMEMBERED = 32
    }
}
