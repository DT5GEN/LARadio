package app.smradio.playback.rec

import app.smradio.R
import app.smradio.debug.DebugLog
import app.smradio.playback.LiveDelay
import app.smradio.text.UiText
import app.smradio.text.resolve

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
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
    /** REC was pressed and nothing is recorded ([message] says why): when, by [SystemClock.uptimeMillis]. Null: no such answer on the display */
    val refusedAt: Long? = null,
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

    override val state: StateFlow<RecState> get() = _state
    private val _state = MutableStateFlow(RecState())

    /** Seconds of audio the player has buffered ahead (set by PlaybackService every second). */
    @Volatile var aheadMs: Long = 0

    /** How far the listener is behind the air after a pause (set together with [aheadMs]). */
    @Volatile var behindMs: Long = 0

    /** the title whose sound the player has reached, written like the marks in [buf]; null: none yet */
    private var heardTitle: String? = null

    val tap = Tap()

    private val lock = Any()
    private val io = Executors.newSingleThreadExecutor()
    private val verifyExec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** the last minutes of the station's audio with title marks ([StreamBuffer], plain Kotlin) */
    private val buf = StreamBuffer(CHUNK, BUFFER_MS, MAX_BYTES)
    private var fmt: RecFormat? = null
    private var metaint = 0
    private var icyBitrate = 0
    private var icyName: String? = null
    private var currentTitle: String? = null
    private var currentRaw: String? = null
    /** the station plays over HLS: audio comes from segments ([HlsSegmentDemux]), titles from their ID3 tags */
    private var hlsMode = false
    /** HLS: a segment the player loads twice is recorded once */
    private val seenSegments = SeenSegments(SEGMENTS_REMEMBERED)
    /** the bitrate from the frames of the stream: the network brings them in bursts, not in real time */
    private val clock = StreamClock()
    /** for the display: the codec and the bitrate of what is received (D-286) */
    private val rate = StreamRate()
    private val _air = MutableStateFlow(AirStream())
    val air: StateFlow<AirStream> get() = _air
    private var chosenUrl: String? = null
    private var catalogKbps = 0
    /** the chosen stream is connected: its format and its header are known */
    private var connected = false
    private var variant: String? = null
    /** HLS: bumped when the station or its stream changes, so a segment still loading from before is ignored */
    private var hlsGeneration = 0
    private var sawTitle = false
    /** when the last title came */
    private var titleAt = 0L
    private var active: ActiveTake? = null
    private var message: UiText? = null
    private var armed: RecMeta? = null
    private var armedAt = 0L
    /** the user was told that this song is not recorded: the place of its mark, and until when a second press records it anyway */
    private var warnedOf: Long? = null
    private var warnedUntil = 0L
    private var refusedAt: Long? = null
    /** what came up while a refusal was being read: said after it */
    private var sayLater: UiText? = null
    private var lastPublish = 0L
    /** the stream that is being tapped now (non-HLS), reopened by [Background] after a switch */
    private var streamUrl: String? = null
    private var background: Background? = null
    /** the station the player is on, to tell whether the background recording is of this station */
    private var currentStation: String? = null
    private val backgroundExec = Executors.newSingleThreadExecutor()

    /** the connection the station's stream comes from; what an older one still brings is not recorded */
    private var live: Any? = null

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
                            val insists = warnedOf != null && SystemClock.elapsedRealtime() <= warnedUntil && warnedOf == (listeningPlace().mark?.absPos ?: NO_MARK)
                            warnedOf = null
                            answered()
                            begin(meta, confirmed = insists)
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
            val place = listeningPlace()
            val cur = place.mark ?: return null
            val pos = if (cur.music && cur.fromStart) ((place.abs - cur.absPos) * 1000 / bytesPerSec()).toLong() else null
            return SongClock(cur.title, pos)
        }
    }

    /**
     * The player has reached the sound this title came with. It names the song that is heard even when the bitrate
     * points elsewhere (D-162). [title]: as [IcyMetadata.streamTitle] or [IcyMetadata.id3Track] gave it.
     */
    fun onHeard(title: String) {
        synchronized(lock) { heardTitle = shownTitle(IcyMetadata.classify(title, icyName)) }
    }

    /** The player dropped everything it held (stopped, or a new one was built): what comes next is heard at once. */
    fun onPlayerEmptied() {
        synchronized(lock) { heardTitle = null; aheadMs = 0 }
    }

    /** Cancel the "wait for the next song" state without recording. */
    override fun disarm() {
        io.execute {
            synchronized(lock) {
                if (armed != null) { armed = null; say(UiText.res(R.string.rec_arm_cancelled)); publish(force = true) }
            }
        }
    }

    /** A recording has begun or is saved; the switch of the phone for the feedback of touches rules it. */
    private fun buzz(bump: VibrationEffect = VibrationEffect.createOneShot(BUZZ_MS, VibrationEffect.DEFAULT_AMPLITUDE)) {
        try {
            val v = context.getSystemService(Vibrator::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 33) v.vibrate(bump, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)) else v.vibrate(bump)
        } catch (_: Throwable) {
        }
    }

    /** The player takes this stream of the station; [kbps]: of the catalogue, 0 if it does not know. */
    fun onStreamChosen(url: String, kbps: Int) {
        synchronized(lock) {
            catalogKbps = kbps
            if (url != chosenUrl) { chosenUrl = url; forgetAir() }
            countAir()
        }
    }

    private fun forgetAir() { connected = false; variant = null; rate.reset() }

    private fun countAir() {
        val now = SystemClock.elapsedRealtime()
        rate.update(now, if (connected) clock.bytes else 0, if (connected) clock.ms else 0, if (connected) icyBitrate else 0, catalogKbps)
        val seen = AirStream(if (connected) fmt?.name.orEmpty() else "", rate.kbps)
        if (seen == _air.value) return
        _air.value = seen
        if (connected) DebugLog.i("REC", "поток: ${seen.codec.ifEmpty { "формат неизвестен" }} ${seen.kbps} кбит/с · по кадрам ${clock.bytesPerSec()?.let { "%.1f".format(it / 125) } ?: "—"}, заголовок $icyBitrate, каталог $catalogKbps")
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
                if (refusedAt != null) answered()
                warnedOf = null
                chosenUrl = null
                catalogKbps = 0
                forgetAir()
                buf.clear()
                currentTitle = null
                currentRaw = null
                hlsMode = false
                hlsGeneration++
                seenSegments.clear()
                clock.reset()
                heardTitle = null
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
                    HlsRoute.Kind.SEGMENT -> if (seenSegments.add("$url#$position")) {
                        // another folder: another variant of the broadcast, maybe with another bitrate
                        val folder = url.substringBefore('?').substringBeforeLast('/')
                        if (variant != null && folder != variant) rate.recount(clock.bytes, clock.ms)
                        variant = folder
                        Segment()
                    } else nothing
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
            fmt = RecFormat.ofContentType(ct) // null: playlists, video...
            if (fmt != null) {
                if (url != streamUrl) clock.reset() // another stream of the station, maybe with another bitrate
                streamUrl = url
            }
            metaint = metaintHeader?.toIntOrNull() ?: 0
            icyBitrate = br?.substringBefore(',')?.trim()?.toIntOrNull() ?: 0
            icyName = name?.trim()?.takeIf { it.isNotEmpty() }
            connected = fmt != null
            publish(force = true)
            return Stream(IcyDemux(metaint)).also { live = it }
        }

        /** Each connection counts its own bytes: audio and title blocks come apart by their place in the stream. */
        private inner class Stream(private val demux: IcyDemux) : Connection() {
            private var warned = false

            override fun onBytes(b: ByteArray, off: Int, n: Int) = guard {
                synchronized(lock) {
                    if (fmt == null || live !== this) return@synchronized
                    demux.feed(b, off, n, ::appendAudio) { raw -> onBlock(raw); true }
                    publish(force = false)
                }
            }

            private fun onBlock(raw: ByteArray) {
                if (IcyMetadata.isText(raw)) return onMetadata(raw)
                if (!warned) DebugLog.w("REC", "на месте названия песни не текст (${raw.size} Б): счёт байтов эфира сбился, в записи будут пропуски")
                warned = true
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
            try { block() } catch (t: Throwable) { DebugLog.w("REC", "сбой при записи куска эфира: ${t.javaClass.simpleName}: ${t.message}") }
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
        clock.reset()
        publish(force = true)
    }

    private fun hlsAudio(format: HlsSegmentDemux.Format?, b: ByteArray, off: Int, n: Int) {
        val f = RecFormat.of(format) ?: return
        if (fmt != f) {
            if (fmt != null) {
                // a quality switch to another codec: the buffer and the file cannot mix the two
                DebugLog.i("REC", "HLS: формат сменился ${fmt?.ext} → ${f.ext}")
                if (active != null) finish()
                buf.clear()
                clock.reset()
            }
            fmt = f
        }
        connected = true
        appendAudio(b, off, n)
    }

    private fun onId3(frames: Map<String, String>) {
        IcyMetadata.id3Track(frames["TIT2"], frames["TPE1"])?.let(::onTitle)
    }

    // ------------------------------------------------------------------ stream parsing (under lock)

    private fun onMetadata(raw: ByteArray) {
        IcyMetadata.streamTitle(raw)?.let(::onTitle)
    }

    /** A title from the station (ICY StreamTitle, or ID3 of an HLS segment): a mark in the buffer. */
    private fun onTitle(title: String) {
        if (title.isEmpty() || title == currentRaw) return
        currentRaw = title
        val parsed = IcyMetadata.classify(title, icyName)
        val music = parsed.music
        val shown = shownTitle(parsed)
        currentTitle = if (music && shown.isNotEmpty()) shown else null
        // the first title of a connection is "whatever is playing now": it is not a real song start
        DebugLog.i("REC", "метка эфира: «$shown» · песня=$music · с начала=$sawTitle · ждём=${armed != null} · пишем=${active != null} · исходное: ${title.take(80)}")
        buf.mark(shown, fromStart = sawTitle, music = music)
        sawTitle = true
        titleAt = SystemClock.elapsedRealtime()
        val m = buf.marks.last()
        active?.let { if (RecPress.stopsAt(it.kind, RecPress.Mark(m.music, m.fromStart))) finish() }
        if (armed != null && active == null && m.music && m.fromStart && shown.isNotEmpty()) startArmed(m)
    }

    private fun shownTitle(t: IcyTitle): String = app.smradio.decodeEntities(t.text)

    /** The awaited song begins right now: its first byte is the next one we receive. */
    private fun startArmed(m: StreamMark) {
        val meta = armed ?: return
        armed = null
        val f = fmt ?: return say(UiText.res(R.string.rec_format_unsupported))
        val sink = openSink(m.title, meta.stationName ?: icyName, f) ?: return say(UiText.res(R.string.rec_file_failed))
        active = ActiveTake(sink.first, m.title, partial = false, kind = RecPress.Kind.SONG, startedAt = SystemClock.elapsedRealtime(), meta = meta, close = sink.second, ext = f.ext)
        active?.let(::onSongStarted)
        buzz()
        say(UiText.res(R.string.rec_started, m.title))
        publish(force = true)
    }

    private fun appendAudio(b: ByteArray, off: Int, n: Int) {
        if (n <= 0) return
        val now = SystemClock.elapsedRealtime()
        clock.feed(fmt, b, off, n)
        val keepFrom = listeningPlace().keepFrom((bytesPerSec() * BUFFER_MS / 1000).toLong(), buf.total, MAX_BYTES)
        buf.append(b, off, n, now, keepFrom)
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
        if (armed != null && active == null && noSongTitles()) {
            val meta = armed
            armed = null
            DebugLog.i("REC", "название не меняется уже ${(now - titleAt) / 60_000} мин: станция не присылает названий песен, пишу с этого места")
            begin(meta)
        }
        if (armed != null && now - armedAt > ARM_TIMEOUT_MS) { armed = null; say(UiText.res(R.string.rec_arm_timeout)) }
    }

    // ------------------------------------------------------------------ recording (under lock)

    /** The bitrate of the stream, never the speed of the network: that drops to nothing while the player is full (D-162). */
    private fun bytesPerSec(): Double =
        clock.bytesPerSec()
            ?: icyBitrate.takeIf { it > 0 }?.let { it * 125.0 }
            ?: buf.bytesPerSec(SystemClock.elapsedRealtime(), 16_000.0)

    private fun listeningPlace(): ListeningPlace = ListeningPlace.find(buf, aheadMs, bytesPerSec(), heardTitle)

    /** For the phone log: which song REC takes and why. */
    private fun logPlace(p: ListeningPlace) {
        val rate = bytesPerSec()
        val source = when {
            clock.bytesPerSec() != null -> "по кадрам"
            icyBitrate > 0 -> "со слов станции"
            else -> "по скорости сети"
        }
        val why = when (p.how) {
            ListeningPlace.How.RATE -> "по битрейту, названия плеер ещё не сообщал"
            ListeningPlace.How.TITLE_AGREES -> "битрейт и название в плеере совпали"
            ListeningPlace.How.TITLE -> "по названию в плеере, битрейт указывал на «${p.byRate?.title ?: "—"}»"
            ListeningPlace.How.TITLE_UNKNOWN -> "по битрейту, названия «$heardTitle» в буфере нет"
        }
        fun back(abs: Long) = "−${((buf.total - abs) / rate).toInt()} с"
        DebugLog.i("REC", "слушатель на ${back(p.abs)} от эфира, в песне «${p.mark?.title ?: "—"}» ($why) · в плеере запас ${aheadMs / 1000} с · " +
            "${(rate / 125).toInt()} кбит/с $source · буфер записи от ${back(buf.start)}")
        DebugLog.i("REC", "метки в буфере: " + buf.marks.joinToString { "${back(it.absPos)} «${it.title}»" }.ifEmpty { "нет" })
    }

    private fun noSongTitles(): Boolean = (metaint == 0 && !hlsMode) || RecPress.noSongTitles(
        buf.marks.size, buf.marks.singleOrNull()?.let { RecPress.Mark(it.music, it.fromStart) }, SystemClock.elapsedRealtime() - titleAt,
    )

    private fun begin(meta: RecMeta?, confirmed: Boolean = false) {
        val station = meta?.stationName ?: icyName
        val cont = meta?.continuous == true
        val bufferStart = buf.start
        // where the listener is: the player still holds minutes that are received and not heard yet
        val place = listeningPlace()
        if (!buf.isEmpty) logPlace(place)
        val playAbs = place.abs
        val titles = !noSongTitles()
        var cur = if (cont || !titles) null else place.mark
        // a jingle may come first: the song after it is not heard yet either
        var next = if (cont || !titles) null else place.next
        val songAhead = if (cont || !titles) null else buf.marks.firstOrNull { it.absPos > playAbs && it.music && it.fromStart }
        val decision = RecPress.decide(
            RecPress.Input(
                formatSupported = fmt != null,
                hasAudio = !buf.isEmpty,
                continuous = cont,
                wholeOnly = meta?.wholeOnly == true,
                titles = titles,
                current = cur?.let { RecPress.Mark(it.music, it.fromStart) },
                confirmed = confirmed,
                upcoming = (songAhead ?: next)?.let { RecPress.Mark(it.music, it.fromStart) },
                behind = LiveDelay.isBehind((behindMs / 1000).toInt()),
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
                warn(cur, RecPress.CONFIRM_MS)
                DebugLog.i("REC", "метка «${cur?.title}» считается не песней — жду подтверждения")
                return say(UiText.res(R.string.rec_confirm_jingle))
            }
            RecPress.Decision.FORCE -> {
                if (f != null) startForced(meta, station, f, playAbs, cur, songAhead?.absPos)
                return
            }
            RecPress.Decision.NOT_WHOLE -> return refuse(R.string.rec_not_whole, cur)
            RecPress.Decision.NOT_A_SONG -> return refuse(R.string.rec_not_a_song, cur)
            RecPress.Decision.RECORD_UPCOMING -> {
                if (f == null) return
                DebugLog.i("REC", "прямой эфир, следующая песня уже пришла: ${songAhead?.title} — пишу её с начала")
                say(UiText.res(if (cur?.music == false) R.string.rec_arm_after_jingle else R.string.rec_arm_song_started))
                val from = songAhead?.absPos ?: playAbs
                cur = songAhead
                next = buf.marks.firstOrNull { it.absPos > from }
            }
            RecPress.Decision.RECORD -> if (f == null) return
        }
        val startAbs = (cur?.absPos ?: playAbs).coerceAtLeast(bufferStart)
        val title = if (cont) context.getString(R.string.rec_title_air, clockNow()) else cur?.title ?: currentTitle.takeIf { songAhead == null }
        val partial = !cont && (cur == null || !cur.fromStart || cur.absPos < bufferStart)
        // without a mark of its own it goes on over jingles, up to the next song
        val endAbs = if (cur != null) next?.absPos else songAhead?.absPos
        if (cont) say(UiText.res(R.string.rec_air_running))

        val sink = openSink(title, station, f) ?: return say(UiText.res(R.string.rec_file_failed))
        val a = ActiveTake(sink.first, title, partial,
            kind = when {
                cont -> RecPress.Kind.AIR
                cur != null -> RecPress.Kind.SONG
                else -> RecPress.Kind.UNTIL_NEXT_SONG
            }, startedAt = SystemClock.elapsedRealtime(), meta = meta, close = sink.second, ext = f.ext)
        backfill(a, startAbs, endAbs ?: buf.total)
        active = a
        onSongStarted(a)
        // a song that is over already is saved at once: the bump of its end is enough
        if (endAbs != null) return finish()
        buzz()
        if (!cont && !titles && meta?.wholeOnly == true) say(UiText.res(R.string.rec_no_titles))
        publish(force = true)
    }

    /** The user hears a song the metadata calls a jingle: record from the listening position until STOP. */
    private fun startForced(meta: RecMeta?, station: String?, f: RecFormat, playAbs: Long, cur: StreamMark?, /** from the buffer: where the next song begins */ end: Long?) {
        DebugLog.i("REC", "запись по решению пользователя: метка «${cur?.title}» считалась не песней")
        val title = context.getString(R.string.rec_title_from, clockNow())
        val sink = openSink(title, station, f) ?: return say(UiText.res(R.string.rec_file_failed))
        val a = ActiveTake(sink.first, title, partial = true, kind = RecPress.Kind.UNTIL_NEXT_SONG, startedAt = SystemClock.elapsedRealtime(), meta = meta, close = sink.second, ext = f.ext, song = cur?.title)
        backfill(a, playAbs, end ?: buf.total)
        active = a
        if (end != null) return finish()
        buzz()
        say(UiText.res(R.string.rec_forced))
        publish(force = true)
    }

    /** A song recording has started: ask its length; a song recorded again keeps its text by itself (D-154). */
    private fun onSongStarted(a: ActiveTake) {
        askLength(a)
        val title = a.song ?: return
        if (a.kind == RecPress.Kind.SONG && store.hasSong(title)) {
            DebugLog.i("REC", "«$title» уже есть в записях — песню записывают снова, сохраняю её текст")
            try { likedAgain(title) } catch (t: Throwable) { Log.w(TAG, "liked again failed", t) }
        }
    }

    /** A song recording asks for the song's length, to end near it if the station sends no next title (D-136). */
    private fun askLength(a: ActiveTake) {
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
    private fun backfill(a: ActiveTake, startAbs: Long, stop: Long) = buf.copy(startAbs, stop, a::write)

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

    override fun switched(): RecPress.Switched? = synchronized(lock) {
        active?.let { RecPress.switched(it.kind, background != null, SystemClock.elapsedRealtime() - it.startedAt, ownConnection = streamUrl != null && !hlsMode) }
    }

    /**
     * The listener switched away while recording (another station or a saved recording). The song is finished on a
     * connection of its own, so it does not end in the middle; at most one such recording runs at a time.
     */
    private fun handOver(a: ActiveTake) {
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
    private inner class Background(val a: ActiveTake, private val url: String, private val deadline: Long) : Runnable {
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
                    val pump = TailPump(a.ext, a.kind, a.song, resp.header("icy-name")) { app.smradio.decodeEntities(it) }
                    reason = pump.pump(body.byteStream(), resp.header("icy-metaint")?.toIntOrNull() ?: 0, a::write, { stopRequested }) {
                        SystemClock.elapsedRealtime() > deadline
                    }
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
    }

    private fun finish() {
        val a = active ?: return
        active = null
        save(a)
    }

    /** Closes [a]'s file, indexes and verifies it. Under [lock]. */
    private fun save(a: ActiveTake) {
        try { a.flushPending() } catch (t: Throwable) { DebugLog.e("REC", "запись хвоста не удалась", t) }
        val tooShort = a.bytes < MIN_BYTES
        val saved = try { a.close(!tooShort) } catch (t: Throwable) { DebugLog.e("REC", "закрытие файла не удалось", t); null }
        val name = saved?.first
        DebugLog.i("REC", "файл закрыт: записано ${a.bytes / 1024} КБ, обрезано до начала кадра ${a.skipped} Б, формат .${a.ext}, сохранён=${saved != null}")
        if (saved != null) {
            val parts = TakeTitle.split(a.title)
            val recId = "r" + System.currentTimeMillis()
            try {
                store.add(
                    Recording(
                        id = recId,
                        uri = saved.second,
                        fileName = saved.first,
                        title = parts.song ?: saved.first.substringBeforeLast('.'),
                        artist = parts.artist,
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
                    val chain = RecVerify.frames(context, uri, saved.first)
                    chain?.let { DebugLog.i("REC", "кадры: ${it.describe()}") }
                    store.update(recId) {
                        it.copy(sizeBytes = r.diskBytes, durationSec = (r.durationMs / 1000).toInt(), broken = false, lostFrames = chain?.lost ?: 0)
                    }
                    keepBestTake(recId)
                } else {
                    DebugLog.e("REC", "проверка файла ✗ $name · ${r.describe()}")
                    store.update(recId) { it.copy(broken = true) }
                    synchronized(lock) { say(UiText.res(R.string.rec_unreadable)) }
                }
            }
        }
        if (!tooShort && name != null) buzz()
        say(
            when {
                tooShort -> UiText.res(R.string.rec_too_short)
                name == null -> UiText.res(R.string.rec_save_failed)
                a.partial -> UiText.res(R.string.rec_saved_partial, name.substringBeforeLast('.'))
                else -> UiText.res(R.string.rec_saved, name.substringBeforeLast('.'))
            }
        )
    }

    /** REC is pressed and nothing is recorded: the line, three red flashes ([RecState.refusedAt]) and two bumps. A second press while it is read records. */
    private fun refuse(why: Int, cur: StreamMark?) {
        val text = UiText.res(why)
        val ms = RecPress.saidMs(text.resolve(context).length)
        DebugLog.i("REC", "не пишу: слышно «${cur?.title ?: "—"}» (песня=${cur?.music}, с начала=${cur?.fromStart}), отставание ${behindMs / 1000} с; повторное нажатие в течение ${ms / 1000} с — записать")
        warn(cur, ms)
        refusedAt = SystemClock.uptimeMillis()
        buzz(VibrationEffect.createWaveform(TWICE, -1))
        show(text, ms)
    }

    private fun warn(cur: StreamMark?, ms: Long) { warnedOf = cur?.absPos ?: NO_MARK; warnedUntil = SystemClock.elapsedRealtime() + ms }

    /** The refusal has been read, or REC is pressed again. */
    private fun answered() { refusedAt = null; message = null; sayLater = null }

    private fun say(text: UiText) {
        DebugLog.i("REC", text.resolve(context))
        if (refusedAt != null) sayLater = text else show(text, SAY_MS)
    }

    private fun show(text: UiText, ms: Long) {
        message = text
        val n = ++said
        publish(force = true)
        main.postDelayed({
            synchronized(lock) {
                if (n != said) return@synchronized
                val later = sayLater
                answered()
                if (later != null) show(later, SAY_MS) else publish(force = true)
            }
        }, ms)
    }
    private var said = 0

    private fun publish(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastPublish < 1_000) return
        lastPublish = now
        countAir()
        val a = active
        _state.value = RecState(
            recording = a != null,
            title = a?.title ?: currentTitle,
            seconds = if (a != null) ((now - a.startedAt) / 1000).toInt() else if (armed != null) ((now - armedAt) / 1000).toInt() else 0,
            canRecord = fmt != null && !buf.isEmpty,
            message = message,
            armed = armed != null,
            background = background?.takeIf { !it.stopRequested }?.a?.title,
            refusedAt = refusedAt,
            backgroundHere = background?.let { !it.stopRequested && it.a.meta?.stationId != null && it.a.meta.stationId == currentStation } == true,
        )
    }

    // ------------------------------------------------------------------ output file

    private fun openSink(title: String?, station: String?, f: RecFormat): Pair<OutputStream, (Boolean) -> Pair<String, String>?>? {
        val (artist, song) = TakeTitle.split(title)
        val base = RecSink.sanitize(title ?: "${station ?: "Radio"} ${SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(Date())}")
        return RecSink.open(context, base, song ?: base, artist, station, f.ext, f.mime, f == RecFormat.MP3)
    }

    companion object {
        private const val TAG = "TrackRecorder"
        private const val CHUNK = 32 * 1024
        private const val BUFFER_MS = 15 * 60 * 1000L
        private const val ARM_TIMEOUT_MS = 15 * 60 * 1000L
        private const val MAX_BYTES = 40L * 1024 * 1024
        private const val BUZZ_MS = 60L
        private val TWICE = longArrayOf(0, 60, 110, 60)
        private const val SAY_MS = 8_000L
        private const val NO_MARK = -1L
        private const val MIN_BYTES = 150_000L
        /** a minute and more of 6-second segments */
        private const val SEGMENTS_REMEMBERED = 32
    }
}
