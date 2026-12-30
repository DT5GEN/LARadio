package app.smradio.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.App
import app.smradio.R
import app.smradio.clip.ClipEar
import app.smradio.clip.ClipException
import app.smradio.clip.ClipFiles
import app.smradio.clip.ClipGallery
import app.smradio.clip.ClipLook
import app.smradio.clip.ClipOrder
import app.smradio.clip.ClipProblem
import app.smradio.clip.ClipRange
import app.smradio.clip.ClipScene
import app.smradio.clip.ClipService
import app.smradio.clip.ClipSound
import app.smradio.clip.ClipStills
import app.smradio.clip.ClipStyle
import app.smradio.clip.ClipWords
import app.smradio.clip.ClipWork
import app.smradio.clip.ClipWorks
import app.smradio.clip.FilmAsk
import app.smradio.clip.OwnMedia
import app.smradio.clip.Pcm
import app.smradio.clip.PcmPlayer
import app.smradio.clip.Shift
import app.smradio.clip.VideoFit
import app.smradio.debug.DebugLog
import app.smradio.lyrics.PrefsRecOffsets
import app.smradio.lyrics.RecLyricsKeeper
import app.smradio.lyrics.SavedLyrics
import app.smradio.playback.rec.Recording
import app.smradio.share.Sending
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the window "send" shows. */
data class SendUi(
    val rec: Recording,
    val step: Step = Step.CHOICE,
    val range: ClipRange = ClipRange.first(rec.durationSec * 1000L),
    /** an edge was moved: the length is nobody's button any more */
    val free: Boolean = false,
    /** how loud the song is along its length; what is not known yet is 0 */
    val loud: FloatArray = FloatArray(COLUMNS),
    /** the lines of the text and when they are sung in this recording; empty: not known */
    val lines: List<Pair<Long, String>> = emptyList(),
    val playing: Boolean = false,
    /** how much of the piece has been heard */
    val heardMs: Long = 0,
    val night: Boolean = false,
    val own: OwnMedia? = null,
    /** the frame chosen by hand; null: by the video */
    val look: ClipLook? = null,
    val shift: Shift = Shift(),
    val sound: ClipSound = ClipSound.SONG,
    val ownSound: Boolean = true,
    /** one frame of the video that is to be */
    val still: Bitmap? = null,
    val percent: Int = 0,
    val problem: ClipProblem? = null,
    /** the ready file */
    val file: File? = null,
    val video: Boolean = false,
    /** put into the gallery; null: not asked for */
    val saved: Boolean? = null,
) {
    enum class Step { CHOICE, PIECE, VIDEO, WORK, DONE }

    /** the words the piece begins with */
    val line: String? get() = ClipRange.lineAt(range, lines)
    val songMs: Long get() = rec.durationSec * 1000L
    val whole: Boolean get() = range == ClipRange.whole(songMs)
    /** the listener's own video, not a photo: it has a length */
    private val film: OwnMedia? get() = own?.takeIf { !it.photo && it.durationMs > 0 }
    /** the piece that is as long as the video; null: there is no video */
    val byVideo: ClipRange? get() = film?.let { ClipRange.at(songMs, it.durationMs.coerceAtLeast(1_000), range.startMs) }
    /** what is made: without the song only the video says how long it is */
    val made: ClipRange get() = film?.takeIf { sound == ClipSound.NO_SONG }?.let { ClipRange(range.startMs, it.durationMs.coerceIn(1_000, ClipRange.MOST_MS)) } ?: range
    /** the video goes on when the song is over */
    val cut: Boolean get() = sound != ClipSound.NO_SONG && range == byVideo && range.lengthMs == songMs && (film?.durationMs ?: 0) > songMs
    /** the edge stops here though the song goes on */
    val most: Boolean get() = made.lengthMs == ClipRange.MOST_MS && (if (made === range) songMs else film?.durationMs ?: 0) > ClipRange.MOST_MS
    val scene: ClipScene get() = if (own == null) ClipScene(ClipLook.COVER) else ClipScene(look ?: VideoFit.lookOf(own.width, own.height), song = sound != ClipSound.NO_SONG)

    companion object { const val COLUMNS = 120 }
}

/** What the window needs of the phone; fakes in the tests. */
class SendTools(
    val works: ClipWorks,
    val files: ClipFiles,
    val ear: ClipEar,
    val work: ClipWork,
    val words: (Recording) -> ClipWords,
    val lines: (Recording) -> List<Pair<Long, String>>,
    val still: (ClipOrder) -> Bitmap?,
    val look: (Uri) -> OwnMedia?,
    val gallery: (File) -> Boolean,
    val stayAlive: () -> Unit,
    val palette: () -> UiPalette = { ThemePalette.current },
)

/** Sending one recording: whole, a piece of it, or a video (D-242, D-243). A turn of the phone breaks nothing off. */
class SendViewModel(private val tools: SendTools, private val io: CoroutineDispatcher = Dispatchers.IO) : ViewModel() {
    private val _state = MutableStateFlow<SendUi?>(null)
    val state: StateFlow<SendUi?> = _state.asStateFlow()

    /** the radio falls silent for the piece, and goes on when the window is closed */
    var hush: () -> Unit = {}
    var unhush: () -> Unit = {}

    private var loudJob: Job? = null
    private var earJob: Job? = null
    private var stillJob: Job? = null
    private var workJob: Job? = null

    private fun set(f: (SendUi) -> SendUi) = _state.update { it?.let(f) }

    fun open(rec: Recording) {
        DebugLog.i(TAG, "окно отправки: ${rec.fileName}, ${rec.durationSec} с")
        _state.value = SendUi(rec)
        viewModelScope.launch(io) { tools.files.tidy() }
    }

    /** Closes everything; a file that was never handed over is not needed any more. */
    fun close() {
        val s = _state.value ?: return
        workJob?.cancel()
        listOf(loudJob, earJob, stillJob).forEach { it?.cancel() }
        tools.ear.stop()
        tools.works.forget()
        forget(s)
        _state.value = null
        unhush()
    }

    private var sent = false
    private fun forget(s: SendUi) {
        s.file?.takeIf { !sent }?.let(tools.files::delete)
        sent = false
    }

    /** One step back; from the first one the window closes. A work is only ended by its button. */
    fun back() {
        val s = _state.value ?: return
        when (s.step) {
            SendUi.Step.WORK -> Unit
            SendUi.Step.CHOICE -> close()
            SendUi.Step.PIECE -> close()
            SendUi.Step.VIDEO -> set { it.copy(step = SendUi.Step.PIECE, problem = null) }
            SendUi.Step.DONE -> { forget(s); set { it.copy(step = if (s.video) SendUi.Step.VIDEO else SendUi.Step.PIECE, file = null, saved = null) } }
        }
    }

    fun piece() {
        set { it.copy(step = SendUi.Step.PIECE) }
        val rec = _state.value?.rec ?: return
        viewModelScope.launch { val lines = withContext(io) { tools.lines(rec) }; set { it.copy(lines = lines) } }
        loudJob?.cancel()
        loudJob = viewModelScope.launch {
            val job = coroutineContext
            val loud = try {
                withContext(io) { tools.works.loudness(rec, SendUi.COLUMNS, { job.isActive }) { part -> set { it.copy(loud = part) } } }
            } catch (e: Exception) {
                if (!isActive) throw e
                DebugLog.w(TAG, "громкость не прочитана: ${e.message}")
                return@launch
            }
            set { it.copy(loud = loud) }
        }
    }

    fun length(ms: Long) = range(free = false) { ClipRange.at(it.songMs, ms, it.range.startMs) }
    fun whole() = range(free = false) { ClipRange.whole(it.songMs) }
    /** As long as the listener's video. */
    fun byVideo() = range(free = false) { it.byVideo ?: it.range }
    fun start(ms: Long) = range { ClipRange.at(it.songMs, it.range.lengthMs, ms) }

    /** One edge of the piece goes to [ms], the other one stays. */
    fun edge(first: Boolean, ms: Long) = range(free = true, end = !first) { if (first) it.range.from(ms, it.songMs) else it.range.until(ms, it.songMs) }

    /** A little earlier or later: a finger on the bar is seconds wide. */
    fun nudge(ms: Long) = range { ClipRange.at(it.songMs, it.range.lengthMs, it.range.startMs + ms) }
    /** To the line of the song before or after. */
    fun toLine(forward: Boolean) = range { ClipRange.toLine(it.range, it.songMs, it.lines, forward)?.let { ms -> ClipRange.at(it.songMs, it.range.lengthMs, ms) } ?: it.range }

    /** The piece is another one: the old one is not heard any more, the new one is as soon as the finger rests; [end]: only how it ends; [free]: see [SendUi.free], null: as before. */
    private fun range(free: Boolean? = null, end: Boolean = false, f: (SendUi) -> ClipRange) {
        val s = _state.value ?: return
        val r = f(s)
        val now = free ?: s.free
        if (r == s.range && now == s.free) return
        silence()
        set { it.copy(range = r, free = now, problem = null) }
        if (s.step == SendUi.Step.PIECE) play(REST_MS, end)
    }

    /** About how many seconds the video will be made. */
    fun workSec(s: SendUi): Int = (s.made.lengthMs / 1000f * tools.works.pace(s.own != null)).toInt() + 1

    fun listen() { if (_state.value?.playing == true) silence() else play(0) }

    /** After [rest], around and around until something else is chosen. */
    private fun play(rest: Long, end: Boolean = false) {
        val asked = System.nanoTime()
        earJob?.cancel()
        earJob = viewModelScope.launch {
            val job = coroutineContext
            // it is read a little before the finger has rested long enough
            delay(minOf(rest, READ_MS))
            val s = _state.value ?: return@launch
            val first = CompletableDeferred<Pcm?>()
            val range = if (end && s.range.lengthMs > END_MS) ClipRange(s.range.endMs - END_MS, END_MS) else s.range
            val before = range.startMs - s.range.startMs
            launch(io) { tools.works.listen(s.rec, range, { job.isActive }, first::complete); first.complete(null) }
            delay(rest - minOf(rest, READ_MS))
            hush()
            set { it.copy(playing = true, heardMs = before) }
            val pcm = first.await()
            if (pcm == null) { set { it.copy(playing = false, problem = ClipProblem.SONG) }; return@launch }
            var told = false
            do {
                var over = false
                tools.ear.play(pcm) { over = true }
                while (!over) {
                    delay(TICK_MS)
                    val heard = tools.ear.heardMs
                    if (!told && heard > 0) { told = true; DebugLog.i(TAG, "отрывок с ${range.startMs} мс: звук через ${(System.nanoTime() - asked) / 1_000_000 - heard} мс после остановки пальца") }
                    set { it.copy(heardMs = before + heard) }
                }
            } while (!tools.ear.taken && !end)
            set { it.copy(playing = false, heardMs = 0) }
        }
    }

    private fun silence() {
        earJob?.cancel()
        tools.ear.stop()
        set { it.copy(playing = false, heardMs = 0) }
    }

    fun video() { silence(); set { it.copy(step = SendUi.Step.VIDEO, problem = null) }; still() }
    fun night(on: Boolean) = changed { it.copy(night = on) }
    fun look(look: ClipLook) = changed { it.copy(look = look, shift = Shift()) }
    fun sound(sound: ClipSound) = changed { it.copy(sound = sound) }
    fun ownSound(on: Boolean) = set { it.copy(ownSound = on) }
    fun withoutOwn() = changed { it.copy(own = null, look = null, shift = Shift(), sound = ClipSound.SONG) }

    fun own(uri: Uri) {
        viewModelScope.launch {
            val own = withContext(io) { tools.look(uri) }
            DebugLog.i(TAG, "своё видео: ${own?.let { "${if (it.photo) "фото" else "видео"} ${it.width}×${it.height}, поворот ${it.degrees}, ${it.durationMs / 1000} с, звук ${it.sound}" } ?: "не читается"}")
            if (own == null) set { it.copy(problem = ClipProblem.VIDEO) } else changed { it.copy(own = own, look = null, shift = Shift(), sound = if (own.sound) ClipSound.BOTH else ClipSound.SONG) }
        }
    }

    /** The finger moves the video in its window; [dx], [dy]: parts of the window. */
    fun drag(dx: Float, dy: Float) = changed { s ->
        val own = s.own
        val window = s.scene.window
        if (own == null || window == null) s else s.copy(shift = VideoFit.dragged(s.shift, dx, dy, own.width, own.height, window))
    }

    private fun changed(f: (SendUi) -> SendUi) { set { f(it).copy(problem = null) }; still() }

    fun order(s: SendUi) = ClipOrder(s.rec, s.made, ClipStyle(s.scene, s.night, tools.palette()), tools.words(s.rec), s.own, s.shift, s.sound, s.ownSound)

    /** Drawn anew after every change; while one is being drawn the changes wait, and the last of them counts. */
    private fun still() {
        if (stillJob?.isActive == true) { again = true; return }
        stillJob = viewModelScope.launch {
            do {
                again = false
                val s = _state.value ?: return@launch
                val picture = try { withContext(io) { tools.still(order(s)) } } catch (e: Exception) {
                    if (!isActive) throw e
                    DebugLog.w(TAG, "кадр не нарисован: ${e.javaClass.simpleName} ${e.message}")
                    null
                }
                set { it.copy(still = picture ?: it.still) }
            } while (again)
        }
    }
    private var again = false

    /** What the camera needs, or the volume of the song in the chosen video; the radio is silent until the window closes. */
    fun film(recording: Boolean): FilmAsk? {
        val s = _state.value ?: return null
        silence()
        hush()
        return FilmAsk(s.rec, s.range, s.night, tools.words(s.rec), recording, s.own, s.shift, if (s.own == null) ClipLook.TALL else s.scene.look, s.lines)
    }

    fun make(video: Boolean) {
        val s = _state.value ?: return
        if (workJob?.isActive == true) return
        silence()
        set { it.copy(step = SendUi.Step.WORK, percent = 0, problem = null, video = video, saved = null) }
        tools.work.percent.value = 0
        tools.work.cancel = ::cancel
        if (video) tools.stayAlive()
        workJob = viewModelScope.launch {
            val job = coroutineContext
            var file: File? = null
            var problem: ClipProblem? = null
            try {
                file = withContext(io) {
                    if (!video) tools.works.sound(s.rec, s.range) { job.isActive }
                    else tools.works.video(order(s), { job.isActive }) { part ->
                        val p = (part * 100).toInt()
                        tools.work.percent.value = p
                        set { it.copy(percent = p) }
                    }
                }
            } catch (e: ClipException) {
                problem = e.problem
            } finally {
                tools.work.percent.value = null
                if (!isActive) file?.let(tools.files::delete)
            }
            set { if (file != null) it.copy(step = SendUi.Step.DONE, file = file) else it.copy(step = if (video) SendUi.Step.VIDEO else SendUi.Step.PIECE, problem = problem) }
        }
    }

    fun cancel() {
        if (workJob?.isActive != true) return
        DebugLog.i(TAG, "сборка отменена")
        workJob?.cancel()
        tools.work.percent.value = null
        set { it.copy(step = if (it.video) SendUi.Step.VIDEO else SendUi.Step.PIECE) }
    }

    /** The file has gone to the window of the phone: the other app reads it when it likes. */
    fun handedOver() { sent = true }

    fun toGallery() {
        val f = _state.value?.file ?: return
        viewModelScope.launch {
            val ok = withContext(io) { tools.gallery(f) }
            set { it.copy(saved = ok) }
        }
    }

    override fun onCleared() { close(); super.onCleared() }

    companion object {
        const val TAG = "Clip"
        private const val TICK_MS = 80L
        /** the finger stands so long before the piece is heard */
        const val REST_MS = 400L
        /** how it ends is heard from here */
        private const val END_MS = 6_000L
        private const val READ_MS = 60L

        fun factory(app: App): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val c = app.container
                val offsets = PrefsRecOffsets(app)
                val stills = ClipStills(app)
                SendViewModel(
                    SendTools(
                        c.clip.works, c.clip.files, PcmPlayer(app) { !c.recording.recorder.state.value.recording }, c.clip.work,
                        words = { r -> wordsOf(r, c.network.catalog.full.stations.find { it.id == r.stationId }?.frequency, app.getString(R.string.clip_from_air)) },
                        lines = { r -> linesOf(r, c.songs.savedLyrics.items.value, offsets.all()[r.id]) },
                        still = stills::of,
                        look = { OwnMedia.look(app, it) },
                        gallery = { ClipGallery.save(app, it) },
                        stayAlive = { ClipService.start(app) },
                    ),
                )
            }
        }

        fun wordsOf(r: Recording, frequency: String?, mark: String) = ClipWords(r.title, r.artist, frequency, r.stationName, mark)

        /** The lines of the saved text and when they are sung in the recording; one from the middle of a song has them only when its place in the text is known. */
        fun linesOf(r: Recording, texts: List<SavedLyrics>, offsetMs: Long?): List<Pair<Long, String>> {
            if (r.partial && offsetMs == null) return emptyList()
            val song = RecLyricsKeeper.songs(listOf(r)).firstOrNull()?.song ?: return emptyList()
            return SavedLyrics.find(texts, song)?.lines.orEmpty().filter { it.text.isNotBlank() }.map { it.t - (offsetMs ?: 0) to it.text }
        }

        /** Hands [file] over to the window of the phone; an error text or null. */
        fun send(context: android.content.Context, file: File): String? =
            Sending.open(context, listOf(FileProvider.getUriForFile(context, context.packageName + ".logs", file)), Sending.typeOf(listOf(file.name)))
    }
}
