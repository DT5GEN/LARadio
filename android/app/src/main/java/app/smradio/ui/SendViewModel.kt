package app.smradio.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.App
import app.smradio.R
import app.smradio.clip.CarCutter
import app.smradio.clip.CarPhoto
import app.smradio.clip.CarPlace
import app.smradio.clip.CarShelf
import app.smradio.clip.CarStudio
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
import app.smradio.clip.ClipTheme
import app.smradio.clip.ClipWords
import app.smradio.clip.ClipWork
import app.smradio.clip.ClipWorks
import app.smradio.clip.FilmAsk
import app.smradio.clip.LineShow
import app.smradio.clip.MyCar
import app.smradio.clip.MyCars
import app.smradio.clip.NoCars
import app.smradio.clip.OwnMedia
import app.smradio.clip.Pcm
import app.smradio.clip.PcmPlayer
import app.smradio.clip.Shift
import app.smradio.clip.SubjectCutter
import app.smradio.clip.SungLines
import app.smradio.clip.VideoFit
import app.smradio.debug.DebugLog
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.PrefsRecOffsets
import app.smradio.lyrics.RecLyricsKeeper
import app.smradio.lyrics.SavedLyrics
import app.smradio.lyrics.Song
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What is known of the words of a recording. */
class RecText(
    /** null: its name does not say what song it is */
    val song: Song?,
    /** null: no text of it is kept */
    val lyrics: Lyrics?,
    /** where in the text the recording begins, as the listener has set it; null: not touched yet */
    val offsetMs: Long?,
) {
    /** it is known when the lines are sung */
    val timed: Boolean get() = lyrics?.lines.orEmpty().any { it.text.isNotBlank() }
}

/** What the window "send" shows. */
data class SendUi(
    val rec: Recording,
    val step: Step = Step.CHOICE,
    val range: ClipRange = ClipRange.first(rec.durationSec * 1000L),
    /** an edge was moved: the length is nobody's button any more */
    val free: Boolean = false,
    /** how loud the song is along its length; what is not known yet is 0 */
    val loud: FloatArray = FloatArray(COLUMNS),
    /** the lines of the text and when they are sung in this recording, with the empty ones between them; empty: not known */
    val sung: List<Pair<Long, String>> = emptyList(),
    /** are they seen in the video */
    val show: LineShow = LineShow.IN,
    /** null: not looked for yet */
    val words: RecText? = null,
    val playing: Boolean = false,
    /** how much of the piece has been heard */
    val heardMs: Long = 0,
    val theme: ClipTheme = ClipTheme.SUNSET,
    /** the listener's own cars, and the look behind the first of them */
    val cars: MyCars = MyCars(),
    val backdrop: ClipTheme = ClipTheme.SUNSET,
    val own: OwnMedia? = null,
    /** the piece as it was without a video: without it, or with another one, it is as long again */
    val before: Before? = null,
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
    /** where the pages of the text were opened from */
    val from: Step = Step.PIECE,
    /** the piece is chosen for the video and leads back to it */
    val forVideo: Boolean = false,
) {
    @Serializable
    data class Before(val lengthMs: Long, val free: Boolean)

    enum class Step { CHOICE, PIECE, VIDEO, WORK, DONE, /** the text is put right along this recording */ SYNC, /** a text is looked for */ FIND }

    val lines: List<Pair<Long, String>> by lazy(LazyThreadSafetyMode.NONE) { sung.filter { it.second.isNotBlank() } }
    /** what is sung in what is made */
    val piece: SungLines by lazy(LazyThreadSafetyMode.PUBLICATION) { SungLines(sung, made.startMs, made.lengthMs) }
    private val shown: Boolean get() = show == LineShow.IN && piece.any && sound != ClipSound.NO_SONG
    /** the words the piece begins with */
    val line: String? get() = ClipRange.lineAt(range, lines)
    val songMs: Long get() = rec.durationSec * 1000L
    val whole: Boolean get() = range == ClipRange.whole(songMs)
    /** the piece may be so long */
    val mostMs: Long get() = film?.durationMs?.coerceIn(TINY_MS, ClipRange.MOST_MS) ?: ClipRange.MOST_MS
    /** the video ends sooner than the song might */
    val short: Boolean get() = mostMs < minOf(songMs, ClipRange.MOST_MS)
    /** the listener's own video, not a photo: it has a length */
    private val film: OwnMedia? get() = own?.takeIf { !it.photo && it.durationMs > 0 }
    /** the piece that is as long as the video; null: there is no video */
    val byVideo: ClipRange? get() = if (film == null) null else ClipRange.at(songMs, mostMs, range.startMs)
    /** what is made: without the song only the video says how long it is */
    val made: ClipRange get() = if (film != null && sound == ClipSound.NO_SONG) ClipRange(range.startMs, mostMs) else range
    /** the video goes on when the song is over */
    val cut: Boolean get() = sound != ClipSound.NO_SONG && range == byVideo && range.lengthMs == songMs && (film?.durationMs ?: 0) > songMs
    /** the edge stops here though the song goes on */
    val most: Boolean get() = made.lengthMs == ClipRange.MOST_MS && (if (made === range) songMs else film?.durationMs ?: 0) > ClipRange.MOST_MS
    /** the car that is seen now */
    val mine: MyCar? get() = cars.now.takeIf { theme == ClipTheme.OWN }
    private val drawn: ClipTheme get() = if (theme == ClipTheme.OWN) mine?.ground ?: backdrop else theme
    val scene: ClipScene get() = if (own == null) ClipScene(ClipLook.COVER, words = shown, theme = drawn, mine = mine) else ClipScene(look ?: VideoFit.lookOf(own.width, own.height), song = sound != ClipSound.NO_SONG, words = shown, theme = drawn, mine = mine)

    /** With this video or photo, or with none: the piece is not longer than the video, and otherwise as long as it was without one. */
    fun with(video: OwnMedia?): SendUi {
        val was = before ?: Before(range.lengthMs, free)
        val s = copy(own = video)
        return if (s.film == null) s.copy(range = ClipRange.at(songMs, was.lengthMs, range.startMs), free = was.free, before = null)
        else minOf(was.lengthMs, s.mostMs).let { s.copy(range = ClipRange.at(songMs, it, range.startMs), free = was.free && it == was.lengthMs, before = was) }
    }

    /** Not longer than the video, wherever the piece came from. */
    fun fitted(): SendUi = if (range.lengthMs <= mostMs) this else copy(range = ClipRange.at(songMs, mostMs, range.startMs), free = false)

    companion object {
        const val COLUMNS = 120
        /** some pictures at least */
        private const val TINY_MS = 200L
    }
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
    val text: (Recording) -> RecText = { RecText(null, null, null) },
    /** a recording by its id, as soon as they are read */
    val find: suspend (String) -> Recording? = { null },
    /** the listener's video may be read after the app was thrown away as well; false: it is not needed any more */
    val hold: (Uri, Boolean) -> Unit = { _, _ -> },
    /** the lines of the song in the video, as it was chosen last */
    val show: () -> LineShow = { LineShow.IN }, val keepShow: (LineShow) -> Unit = {},
    /** the look, as it was chosen last */
    val theme: () -> ClipTheme = { ClipTheme.SUNSET }, val keepTheme: (ClipTheme) -> Unit = {},
    /** the window of the phone where another app is chosen; an error text or null */
    val hand: (android.content.Context, File) -> String? = { context, file -> SendViewModel.send(context, file) },
    /** the listener's own cars, what cuts them out of a photo, and the photo */
    val shelf: CarShelf = NoCars, val cutter: CarCutter = NoCars, val photo: (Uri) -> Bitmap? = { null },
)

/** What brings the window back when the phone has thrown the app away meanwhile. */
@Serializable
private data class KeptSend(
    val rec: String, val step: SendUi.Step, val startMs: Long, val lengthMs: Long, val free: Boolean, /** as it was kept before there were looks */ val night: Boolean = false, val own: String?, val look: ClipLook?,
    val x: Float, val y: Float, val sound: ClipSound, val ownSound: Boolean, val from: SendUi.Step = SendUi.Step.PIECE, val theme: String? = null, val before: SendUi.Before? = null, val forVideo: Boolean = false,
)

/** Sending one recording: whole, a piece of it, or a video (D-242, D-243). A turn of the phone breaks nothing off. */
class SendViewModel(private val tools: SendTools, private val io: CoroutineDispatcher = Dispatchers.IO, private val saved: SavedStateHandle = SavedStateHandle()) : ViewModel() {
    private val _state = MutableStateFlow<SendUi?>(null)
    val state: StateFlow<SendUi?> = _state.asStateFlow()

    /** the radio falls silent for the piece, and goes on when the window is closed */
    var hush: () -> Unit = {}
    var unhush: () -> Unit = {}

    /** the page where an own car is made */
    val studio = CarStudio(tools.shelf, tools.cutter, tools.photo, viewModelScope, io)
    private var keepJob: Job? = null

    private var loudJob: Job? = null
    private var earJob: Job? = null
    private var stillJob: Job? = null
    private var workJob: Job? = null

    private fun set(f: (SendUi) -> SendUi) = _state.update { it?.let(f) }

    private val along = AlongPlay(tools.works, tools.ear, viewModelScope, io, { hush() }) { on, problem -> set { it.copy(playing = on, problem = problem) } }
    /** the lines in the ready video */
    private var madeWith: List<Pair<Long, String>> = emptyList()

    init {
        val kept = saved.get<String>(KEPT)
        viewModelScope.launch {
            if (kept != null) restore(kept)
            _state.map { s -> s?.let(::kept) }.distinctUntilChanged().collect { saved[KEPT] = it }
        }
    }

    private fun kept(s: SendUi): String {
        val step = when (s.step) { SendUi.Step.WORK, SendUi.Step.DONE -> if (s.video) SendUi.Step.VIDEO else SendUi.Step.PIECE; else -> s.step }
        return Json.encodeToString(KeptSend(s.rec.id, step, s.range.startMs, s.range.lengthMs, s.free, false, s.own?.uri?.toString(), s.look, s.shift.x, s.shift.y, s.sound, s.ownSound, if (s.from == SendUi.Step.DONE) SendUi.Step.VIDEO else s.from, s.theme.name, s.before, s.forVideo))
    }

    private suspend fun restore(text: String) {
        val k = try { Json.decodeFromString<KeptSend>(text) } catch (_: IllegalArgumentException) { return }
        val rec = tools.find(k.rec) ?: return
        val own = k.own?.let { uri -> withContext(io) { tools.look(Uri.parse(uri)) } }
        if (_state.value != null) return
        DebugLog.i(TAG, "окно отправки вернулось после выгрузки: ${rec.fileName}, ${k.step}")
        val s = SendUi(rec, range = ClipRange(k.startMs, k.lengthMs), free = k.free, theme = ClipTheme.of(k.theme, k.night), show = tools.show(), from = k.from, forVideo = k.forVideo, cars = withContext(io) { tools.shelf.cars.value })
        // the video may be gone by now, or a shorter one lies in its place
        _state.value = if (own == null) s.copy(before = k.before).with(null) else s.copy(own = own, before = k.before, look = k.look, shift = Shift(k.x, k.y), sound = k.sound, ownSound = k.ownSound).fitted()
        if (k.step == SendUi.Step.CHOICE) return
        words()
        along.place(k.startMs)
        set { it.copy(step = k.step) }
        if (k.step == SendUi.Step.PIECE) loud()
        if (k.step == SendUi.Step.VIDEO) still()
    }

    fun open(rec: Recording) {
        DebugLog.i(TAG, "окно отправки: ${rec.fileName}, ${rec.durationSec} с")
        _state.value = SendUi(rec, show = tools.show(), theme = tools.theme())
        viewModelScope.launch(io) { tools.files.tidy(); tools.shelf.cars.value.let { all -> set { it.copy(cars = all) } } }
    }

    /** Closes everything; a file that was never handed over is not needed any more. */
    fun close() {
        val s = _state.value ?: return
        workJob?.cancel()
        listOf(loudJob, earJob, stillJob).forEach { it?.cancel() }
        loudJob = null
        along.stop()
        studio.close()
        if (keepJob?.isActive == true) { keepJob?.cancel(); tools.shelf.keep() }
        tools.works.forget()
        s.own?.let { tools.hold(it.uri, false) }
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
        if (studio.state.value != null) { studio.back(); return }
        when (s.step) {
            SendUi.Step.WORK -> Unit
            SendUi.Step.CHOICE -> close()
            SendUi.Step.PIECE -> if (s.forVideo) video() else { silence(); set { it.copy(step = SendUi.Step.CHOICE, problem = null) } }
            SendUi.Step.SYNC, SendUi.Step.FIND -> { silence(); if (s.from == SendUi.Step.DONE) words { toReady() } else { set { it.copy(step = s.from) }; words() } }
            SendUi.Step.VIDEO -> set { it.copy(step = SendUi.Step.CHOICE, problem = null) }
            SendUi.Step.DONE -> { forget(s); set { it.copy(step = if (s.video) SendUi.Step.VIDEO else SendUi.Step.PIECE, file = null, saved = null) } }
        }
    }

    /** The ready video is still the same, or it has to be made anew. */
    private fun toReady() {
        val s = _state.value ?: return
        if (s.sung == madeWith) return set { it.copy(step = SendUi.Step.DONE) }
        forget(s)
        set { it.copy(step = SendUi.Step.VIDEO, file = null, saved = null) }
        still()
    }

    /** The words of this recording, by the place in the text that is set now; [then]: when they are there. */
    private fun words(then: () -> Unit = {}) {
        val rec = _state.value?.rec ?: return
        viewModelScope.launch {
            val (lines, text) = withContext(io) { tools.lines(rec) to tools.text(rec) }
            val before = _state.value?.scene?.words to _state.value?.piece?.sample
            set { it.copy(sung = lines, words = text) }
            then()
            val s = _state.value ?: return@launch
            if (s.step == SendUi.Step.VIDEO && before != s.scene.words to s.piece.sample) still()
        }
    }

    /** The text or its place, or whether it is seen, has been changed elsewhere. */
    fun refresh() {
        val s = _state.value ?: return
        val show = tools.show()
        if (show != s.show) { set { it.copy(show = show) }; if (s.step == SendUi.Step.VIDEO) still() }
        if (s.words != null) words()
    }

    /** "Words: yes, no"; while there is nothing to be seen it is the way to put the text right or to find one. */
    fun show() {
        val s = _state.value ?: return
        val on = s.lines.isEmpty() || s.show != LineShow.IN
        val show = if (on) LineShow.IN else LineShow.OUT
        tools.keepShow(show)
        changed { it.copy(show = show) }
        if (s.lines.isEmpty()) { if (s.words?.timed == true) sync() else if (s.words?.song != null) findText() }
    }

    /** The text is put right: this very recording is heard from where the piece begins, on to its end. */
    fun sync() {
        val s = _state.value ?: return
        silence()
        DebugLog.i(TAG, "синхронизация текста: запись ${s.rec.id}, с ${s.range.startMs} мс, сдвиг ${s.words?.offsetMs}")
        set { it.copy(step = SendUi.Step.SYNC, from = s.step, problem = null) }
        along.begin(s.rec, s.range.startMs)
    }

    fun findText() { silence(); set { it.copy(step = SendUi.Step.FIND, from = it.step) } }

    /** The place of the recording that is heard. */
    fun placeMs(): Long = along.placeMs()
    fun syncPlay() { _state.value?.let { along.press(it.rec) } }
    fun seek(ms: Long) { _state.value?.let { along.seek(it.rec, ms) } }

    /** A piece to send as a sound. */
    fun piece() { set { it.copy(step = SendUi.Step.PIECE, forVideo = false, problem = null) }; words(); loud() }

    /** Another piece of the song for the video; its look and the listener's own video stay. */
    fun pieceOfVideo() { set { it.copy(step = SendUi.Step.PIECE, forVideo = true, problem = null) }; loud() }

    private fun loud() {
        val rec = _state.value?.rec ?: return
        // it is read once for a window
        if (loudJob != null) return
        loudJob = viewModelScope.launch {
            val job = coroutineContext
            val loud = try {
                withContext(io) { tools.works.loudness(rec, SendUi.COLUMNS, { job.isActive }) { part -> set { it.copy(loud = part) } } }
            } catch (e: Exception) {
                if (!isActive) throw e
                DebugLog.w(TAG, "громкость не прочитана: ${e.message}")
                loudJob = null
                return@launch
            }
            set { it.copy(loud = loud) }
        }
    }

    fun length(ms: Long) = range(free = false) { ClipRange.at(it.songMs, minOf(ms, it.mostMs), it.range.startMs) }
    fun whole() = range(free = false) { if (it.short) it.byVideo!! else ClipRange.whole(it.songMs) }
    /** As long as the listener's video. */
    fun byVideo() = range(free = false) { it.byVideo ?: it.range }
    fun start(ms: Long) = range { ClipRange.at(it.songMs, it.range.lengthMs, ms) }

    /** One edge of the piece goes to [ms], the other one stays. */
    fun edge(first: Boolean, ms: Long) = range(free = true, end = !first) { if (first) it.range.from(ms, it.songMs, it.mostMs) else it.range.until(ms, it.songMs, it.mostMs) }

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
        val problem = _state.value?.problem
        along.stop()
        set { it.copy(playing = false, heardMs = 0, problem = problem) }
    }

    fun video() { silence(); set { it.copy(step = SendUi.Step.VIDEO, problem = null) }; if (_state.value?.words == null) words(); still() }
    fun theme(theme: ClipTheme) { tools.keepTheme(theme); changed { it.copy(theme = theme) } }

    /** To the listener's own car, in the look that is seen now. */
    fun ownCar() {
        val s = _state.value ?: return
        val ground = s.theme.ground.takeIf { it in MyCar.GROUNDS } ?: s.backdrop
        tools.keepTheme(ClipTheme.OWN)
        s.cars.now?.let { car { it.copy(ground = ground) } }
        changed { it.copy(theme = ClipTheme.OWN, backdrop = ground) }
        if (s.cars.cars.isEmpty()) addCar()
    }
    fun addCar() { _state.value?.let { studio.open(it.mine?.ground ?: it.backdrop) } }
    fun markCar() { _state.value?.mine?.let(studio::marks) }
    fun carDone() = studio.done { theme(ClipTheme.OWN); changed { it.copy(cars = tools.shelf.cars.value) } }
    fun chooseCar(id: String) = shelve { it.choose(id) }
    fun deleteCar(id: String) {
        viewModelScope.launch { withContext(io) { tools.shelf.delete(id) }; changed { it.copy(cars = tools.shelf.cars.value) } }
    }
    fun ground(ground: ClipTheme) { changed { it.copy(backdrop = ground) }; car { it.copy(ground = ground) } }
    fun tiltCar(degrees: Float) = car { it.copy(tilt = degrees) }
    fun mirrorCar() = car { it.copy(mirrored = !it.mirrored) }
    fun sizeCar(size: Float) = car { it.copy(size = size.coerceIn(CarPlace.sizes(it, look, above))) }
    /** To the left or to the right only, in the units of [ClipScene]: it stands on the ground. */
    fun moveCar(by: Float) = car { CarPlace.moved(it, it.aside + by, look, above) }

    private fun car(f: ClipScene.(MyCar) -> MyCar) = shelve { all -> all.now?.let { now -> all.with((_state.value ?: return@shelve all).scene.f(now).sound()) } ?: all }
    /** Seen at once, written down when the finger rests. */
    private fun shelve(f: (MyCars) -> MyCars) {
        val now = f(_state.value?.cars ?: return)
        tools.shelf.set(now)
        changed { it.copy(cars = now) }
        keepJob?.cancel()
        keepJob = viewModelScope.launch { delay(REST_MS); withContext(io) { tools.shelf.keep() } }
    }

    fun look(look: ClipLook) = changed { it.copy(look = look, shift = Shift()) }
    fun sound(sound: ClipSound) = changed { it.copy(sound = sound) }
    fun ownSound(on: Boolean) = set { it.copy(ownSound = on) }
    fun withoutOwn() { _state.value?.own?.let { tools.hold(it.uri, false) }; changed { it.with(null).copy(look = null, shift = Shift(), sound = ClipSound.SONG) } }

    fun own(uri: Uri) {
        viewModelScope.launch {
            val own = withContext(io) { tools.look(uri) }
            DebugLog.i(TAG, "своё видео: ${own?.let { "${if (it.photo) "фото" else "видео"} ${it.width}×${it.height}, поворот ${it.degrees}, ${it.durationMs / 1000} с, звук ${it.sound}" } ?: "не читается"}")
            if (own != null) tools.hold(uri, true)
            if (own == null) set { it.copy(problem = ClipProblem.VIDEO) } else changed { it.with(own).copy(look = null, shift = Shift(), sound = if (own.sound) ClipSound.BOTH else ClipSound.SONG) }
        }
    }

    /** The finger moves the video in its window; [dx], [dy]: parts of the window. */
    fun drag(dx: Float, dy: Float) = changed { s ->
        val own = s.own
        val window = s.scene.window
        if (own == null || window == null) s else s.copy(shift = VideoFit.dragged(s.shift, dx, dy, own.width, own.height, window))
    }

    /** The frame is seen close, or not any more: it is drawn as fine as it has to be. */
    fun fine(on: Boolean) { if (fine != on) { fine = on; if (_state.value?.step == SendUi.Step.VIDEO) still() } }
    private var fine = false

    private fun changed(f: (SendUi) -> SendUi) { set { f(it).copy(problem = null) }; still() }

    fun order(s: SendUi) = ClipOrder(s.rec, s.made, ClipStyle(s.scene, tools.palette()), tools.words(s.rec), s.own, s.shift, s.sound, s.ownSound, sung = if (s.scene.words) s.piece else SungLines.NONE, fine = fine)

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
        return FilmAsk(s.rec, s.range, s.scene.theme, tools.words(s.rec), recording, s.own, s.shift, if (s.own == null) ClipLook.TALL else s.scene.look, s.sung, s.mine)
    }

    fun make(video: Boolean) {
        val s = _state.value ?: return
        if (workJob?.isActive == true) return
        silence()
        madeWith = s.sung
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
            offer = !video && file != null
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

    /** Hands the ready file over to the window of the phone; an error text or null. */
    fun hand(context: android.content.Context): String? {
        offer = false
        return tools.hand(context, _state.value?.file ?: return null).also { if (it == null) handedOver() }
    }

    /** A sound is sent by the button it was made with: once, not again after a turn of the phone. */
    val offers: Boolean get() = offer
    private var offer = false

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
        private const val KEPT = "send"
        private const val FIND_MS = 10_000L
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
                        text = { r -> textOf(r, c.songs.savedLyrics.items.value, offsets.all()[r.id]) },
                        find = { id -> withTimeoutOrNull(FIND_MS) { c.recording.store.items.mapNotNull { all -> all.find { it.id == id } }.first() } },
                        hold = { uri, on ->
                            val may = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                            // not every app that gives a video allows it; then it is only gone after the phone has thrown us away
                            try { if (on) app.contentResolver.takePersistableUriPermission(uri, may) else app.contentResolver.releasePersistableUriPermission(uri, may) } catch (_: SecurityException) {}
                        },
                        show = c.clip::show, keepShow = c.clip::keepShow, theme = c.clip::theme, keepTheme = c.clip::keepTheme,
                        shelf = c.clip.shelf, cutter = SubjectCutter(app), photo = { uri -> CarPhoto.read(app, uri).also { shotFile(app).delete() } },
                    ),
                    saved = createSavedStateHandle(),
                )
            }
        }

        fun wordsOf(r: Recording, frequency: String?, mark: String) = ClipWords(r.title, r.artist, frequency, r.stationName, mark)

        /** The lines of the saved text, the empty ones too, and when they are sung in the recording; one from the middle of a song has them only when its place in the text is known. */
        fun linesOf(r: Recording, texts: List<SavedLyrics>, offsetMs: Long?): List<Pair<Long, String>> {
            if (r.partial && offsetMs == null) return emptyList()
            val song = RecLyricsKeeper.songs(listOf(r)).firstOrNull()?.song ?: return emptyList()
            return SavedLyrics.find(texts, song)?.lines.orEmpty().map { it.t - (offsetMs ?: 0) to it.text }
        }

        fun textOf(r: Recording, texts: List<SavedLyrics>, offsetMs: Long?): RecText {
            val song = RecLyricsKeeper.songs(listOf(r)).firstOrNull()?.song
            return RecText(song, song?.let { SavedLyrics.find(texts, it) }?.lyrics, offsetMs)
        }

        /** Hands [file] over to the window of the phone; an error text or null. */
        fun send(context: android.content.Context, file: File): String? =
            Sending.open(context, listOf(FileProvider.getUriForFile(context, context.packageName + ".logs", file)), Sending.typeOf(listOf(file.name)))
    }
}
