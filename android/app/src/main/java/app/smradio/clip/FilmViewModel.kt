package app.smradio.clip

import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.App
import app.smradio.debug.DebugLog
import app.smradio.playback.rec.Recording
import app.smradio.ui.ThemePalette
import app.smradio.ui.UiPalette
import java.io.File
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

/** What is to be filmed; with [own] nothing is filmed, only the volume of the song in this video is drawn. */
class FilmAsk(
    val rec: Recording, val range: ClipRange, val night: Boolean, val words: ClipWords, /** a song is being recorded from the air */ val recording: Boolean,
    val own: OwnMedia? = null, val shift: Shift = Shift(), val look: ClipLook = ClipLook.TALL,
)

/** What comes out of the phone now. */
enum class Hears { SPEAKER, WIRE, BLUETOOTH }

data class FilmUi(
    val step: Step = Step.READY,
    /** seconds left of the timer; 0: it begins at once */
    val count: Int = 0,
    /** seconds to walk away from the phone, see [FilmViewModel.TIMERS] */
    val timer: Int = 0,
    val songMs: Long = 0,
    val lengthMs: Long = 0,
    val look: ClipLook = ClipLook.TALL,
    val front: Boolean = true,
    val mic: Boolean = false,
    /** the slider */
    val level: Float = 1f,
    val line: VolumeLine = VolumeLine.FULL,
    /** there is a line before this one */
    val canReturn: Boolean = false,
    /** the line is being drawn anew */
    val drawing: Boolean = false,
    /** the song goes down under the words by itself; null: the voice has the song in it, or there is none */
    val quieter: Boolean? = null,
    val hears: Hears = Hears.SPEAKER,
    val recording: Boolean = false,
    /** the video was not filmed here */
    val given: Boolean = false,
    val percent: Int = 0,
    val saved: Boolean? = null,
    /** the microphone was on, but there is no voice in the video */
    val voiceLost: VoiceLost? = null,
    val problem: ClipProblem? = null,
) {
    enum class Step { /** the song is being read */ WAIT, READY, COUNT, FILM, REVIEW, WORK }
}

enum class VoiceLost { /** another app has the microphone, or it is shut in the phone */ SHUT, /** where it belongs in the song is not known */ PLACE }

/** What the filming needs of the phone; fakes in the tests. */
class FilmTools(
    val works: ClipWorks, val files: ClipFiles, val ear: ClipEar, val mic: ClipMic, val gear: FilmGear, val work: ClipWork,
    val hears: () -> Hears, val gallery: (File) -> Boolean, val stayAlive: () -> Unit, val palette: () -> UiPalette = { ThemePalette.current },
    /** the microphone as it was chosen last */
    val wantsMic: () -> Boolean = { true }, val keepMic: (Boolean) -> Unit = {},
    /** the timer as it was chosen last */
    val timer: () -> Int = { 0 }, val keepTimer: (Int) -> Unit = {},
    /** the key of a tape recorder, by the way the song goes */
    val click: () -> Unit = {},
)

/** Filming oneself in the frame along with a piece of a song, and the volume of the song in what is filmed (D-244, D-245). */
class FilmViewModel(private val ask: FilmAsk, private val tools: FilmTools, private val io: CoroutineDispatcher = Dispatchers.IO) : ViewModel() {
    private val _state = MutableStateFlow(FilmUi(step = FilmUi.Step.WAIT, look = ask.look, lengthMs = ask.range.lengthMs, recording = ask.recording, given = ask.own != null))
    val state: StateFlow<FilmUi> = _state.asStateFlow()

    /** the finger feels it: once for the beginning and every second of the timer, twice for the end */
    var onFeel: (times: Int) -> Unit = {}

    /** a file for another app is ready */
    var onFile: (File) -> Unit = {}

    private var song: Pcm? = null
    private var motion: SoundMotion? = null
    private var raw: File? = null
    private var own: OwnMedia? = null
    private var range = ask.range
    private var voice: Pcm? = null
    private var before: VolumeLine? = null
    private var ready: File? = null
    private var sent = false
    private var job: Job? = null
    private var writer: VolumeLine.Writer? = null
    private var wroteFrom = 0L

    init {
        style()
        if (ask.own == null) { voice(tools.wantsMic()); _state.update { it.copy(timer = tools.timer()) } }
        viewModelScope.launch {
            val alive = coroutineContext
            var why = ClipProblem.SONG
            song = try { withContext(io) { tools.works.piece(ask.rec, ask.range) { alive.isActive } } } catch (e: ClipException) { why = e.problem; null }
            val s = song ?: return@launch _state.update { it.copy(step = FilmUi.Step.READY, problem = why) }
            // a whole song takes a while: what moves in the picture may come later than the camera
            if (ask.own == null) _state.update { it.copy(step = FilmUi.Step.READY) }
            motion = withContext(io) { SoundMotion.of(s) }
            if (ask.own == null) return@launch
            own = ask.own
            voice = try { withContext(io) { tools.works.voice(ask.own, ask.range.lengthMs) { alive.isActive } } } catch (e: ClipException) { _state.update { it.copy(problem = e.problem) }; null }
            _state.update { it.copy(line = VolumeLine.flat(ClipSound.BOTH.level), level = ClipSound.BOTH.level) }
            review()
        }
    }

    internal val gear: FilmGear get() = tools.gear

    private fun style() = tools.gear.style(ClipStyle(ClipScene(_state.value.look), ask.night, tools.palette()), ask.words)

    /** The phone lies on its side or stands; not while it is filmed. */
    fun look(look: ClipLook) {
        held = look
        val s = _state.value
        if (ask.own != null || look == s.look || s.step !in listOf(FilmUi.Step.WAIT, FilmUi.Step.READY)) return
        _state.update { it.copy(look = look) }
        style()
    }

    /** how the phone is held now: what is filmed next looks like this */
    private var held = ask.look

    fun turnCamera() = _state.update { if (it.step == FilmUi.Step.READY) it.copy(front = !it.front) else it }

    /** With the microphone the song begins quieter; the slider may be moved before. */
    fun mic(on: Boolean) { voice(on); tools.keepMic(_state.value.mic) }

    private fun voice(on: Boolean) = _state.update { it.copy(mic = on && tools.mic.allowed, level = if (on && tools.mic.allowed) WITH_VOICE else 1f, hears = tools.hears()) }

    /** Off, three seconds, ten. */
    fun timer() {
        val next = TIMERS[(TIMERS.indexOf(_state.value.timer) + 1) % TIMERS.size]
        tools.keepTimer(next)
        _state.update { it.copy(timer = next) }
    }

    fun looked() = _state.update { it.copy(hears = tools.hears()) }

    /** The player on the sand is pressed. */
    fun press() {
        when (_state.value.step) {
            FilmUi.Step.READY -> film()
            FilmUi.Step.COUNT -> again()
            FilmUi.Step.FILM -> { byHand = true; onFeel(2); tools.gear.cut() }
            else -> Unit
        }
    }
    private var byHand = false
    private var micJob: Job? = null
    private var pressed = 0L

    /** The microphone is let go as soon as it has opened, whatever it is doing now. */
    private fun deaf() { micJob?.invokeOnCompletion { tools.mic.stop() } }

    private fun film() {
        val s = song ?: return
        if (!tools.files.room(ClipCost.filming(ask.range.lengthMs))) return _state.update { it.copy(problem = ClipProblem.SPACE) }
        job?.cancel()
        val file = tools.files.work()
        raw = file
        val mic = _state.value.mic
        val hears = tools.hears()
        val timer = _state.value.timer
        byHand = false
        tools.click()
        writer = VolumeLine.Writer(_state.value.level)
        _state.update { it.copy(step = FilmUi.Step.COUNT, count = timer, problem = null, songMs = 0, hears = hears) }
        job = viewModelScope.launch {
            for (left in timer downTo 2) {
                _state.update { it.copy(count = left) }
                onFeel(1)
                delay(1_000)
            }
            if (timer > 0) _state.update { it.copy(count = 1) }
            onFeel(1)
            pressed = System.nanoTime()
            // the last second is the silence before the song: everything finds its pace in it, and the shake and the click of the key are over
            if (mic) { val old = micJob; micJob = launch(io) { old?.join(); tools.mic.start(ask.range.lengthMs + MIC_MORE_MS) } }
            tools.gear.pulse(FilmPulse({ motion }, { tools.ear.heardMs }) { _state.value.level })
            tools.gear.film(file, ask.range.lengthMs, tools.ear::songUs) { got -> viewModelScope.launch { filmed(file, got, mic, hears) } }
            tools.ear.play(s, null, if (hears == Hears.BLUETOOTH) LEAD_BLUETOOTH_MS else LEAD_MS, { _state.value.level }, null) { tools.gear.cut() }
            DebugLog.i(ClipMaker.TAG, "съёмка: ${ask.range.lengthMs / 1000} с, ${_state.value.look}, ${if (_state.value.front) "передняя" else "задняя"} камера, микрофон ${if (mic) "включён" else "выключен"}, звук: $hears")
            while (true) {
                delay(TICK_MS)
                val ms = tools.ear.heardMs
                if (ms > 0) _state.update { if (it.step == FilmUi.Step.COUNT || it.step == FilmUi.Step.FILM) it.copy(step = FilmUi.Step.FILM, songMs = ms) else it }
            }
        }
    }

    private suspend fun filmed(file: File, got: OwnMedia?, mic: Boolean, hears: Hears) {
        if (file != raw) { file.delete(); return }
        job?.cancel()
        // the place of the first word is asked while the song still has its clock
        val said = if (mic) withContext(io) { micJob?.join(); tools.mic.stop() } else null
        tools.ear.songUs(System.nanoTime())?.let { DebugLog.i(ClipMaker.TAG, "от касания до начала песни: ${(System.nanoTime() - pressed) / 1_000_000 - it / 1000} мс") }
        // nothing hears it any more
        if (!away) { if (!byHand) onFeel(2); tools.click() }
        val firstUs = said?.let { tools.ear.songUs(it.firstNanos) }
        val lastUs = said?.let { tools.ear.songUs(it.lastNanos) }
        val shut = said == null || withContext(io) { VoiceTake.silent(said.samples) }
        tools.ear.stop()
        tools.gear.pulse(null)
        if (got == null || got.durationMs < SHORTEST_MS) {
            DebugLog.i(ClipMaker.TAG, "снято слишком мало: ${got?.durationMs ?: 0} мс")
            file.delete()
            raw = null
            return _state.update { it.copy(step = FilmUi.Step.READY, problem = if (got == null && _state.value.step == FilmUi.Step.FILM) ClipProblem.CODEC else null) }
        }
        own = got
        // the finger on its way to the phone shakes it
        val end = got.durationMs - if (byHand && got.durationMs > SHORTEST_MS + SHAKE_MS) SHAKE_MS else 0
        range = ask.range.copy(lengthMs = end.coerceAtMost(ask.range.lengthMs))
        val lost = when {
            !mic -> null
            shut -> VoiceLost.SHUT
            firstUs == null || lastUs == null || firstUs / 1000 >= range.lengthMs || lastUs <= 0 -> VoiceLost.PLACE
            else -> null
        }
        if (lost != null) DebugLog.w(ClipMaker.TAG, "голоса в видео нет: $lost, отсчётов ${said?.samples?.limit()}, начало ${firstUs?.div(1000)} мс")
        else if (said != null && firstUs != null && lastUs != null) {
            DebugLog.i(ClipMaker.TAG, "голос: ${said.samples.limit() / PcmReader.RATE} с, начат за ${-firstUs / 1000} мс до песни, часы разошлись на ${(lastUs - firstUs) / 1000 - said.samples.limit() * 1000L / PcmReader.RATE} мс")
            voice = withContext(io) { VoiceTake.placed(said.samples, PcmReader.RATE, firstUs, lastUs, (range.lengthMs * PcmReader.RATE / 1000).toInt()) }
        }
        val line = writer?.line() ?: VolumeLine.FULL
        writer = null
        _state.update { it.copy(line = line, level = line.at(0), voiceLost = lost, quieter = if (voice != null && hears != Hears.SPEAKER) false else null) }
        review()
    }

    /** What the song's volume is in the end. */
    private fun line(s: FilmUi) = voice?.takeIf { s.quieter == true }?.let { Quieter.under(it, s.line) } ?: s.line

    /** The video goes around with its sound until something is chosen. */
    private fun review() {
        job?.cancel()
        tools.ear.stop()
        writer = null
        tools.gear.show(own, ask.shift)
        _state.update { it.copy(step = FilmUi.Step.REVIEW, drawing = false, lengthMs = range.lengthMs, songMs = 0) }
        job = viewModelScope.launch {
            val alive = coroutineContext
            val whole = song ?: return@launch
            val count = (range.lengthMs * PcmReader.RATE / 1000).toInt()
            val s = _state.value
            val (line, mix) = withContext(io) { line(s).let { it to ClipMix.of(whole.fitted(count, around = false).faded(), it, voice) } }
            tools.gear.pulse(FilmPulse({ motion }, { tools.ear.heardMs }, line::at))
            while (alive.isActive) {
                play { end -> tools.ear.play(mix, end) }
                if (tools.ear.taken) break
                delay(PAUSE_MS)
            }
        }
    }

    /** Until the song is over. */
    private suspend fun play(begin: (() -> Unit) -> Unit) {
        var over = false
        begin { over = true }
        while (!over) { delay(TICK_MS); val ms = tools.ear.heardMs.coerceIn(0, range.lengthMs); _state.update { it.copy(songMs = ms, level = if (it.drawing && writer == null) it.line.at(ms) else it.level) } }
    }

    /** "Volume": from the beginning with the slider in hand; again: enough, the rest stays as it was. */
    fun draw() {
        val s = _state.value
        if (s.step != FilmUi.Step.REVIEW) return
        if (s.drawing) return drawn()
        val whole = song ?: return
        job?.cancel()
        _state.update { it.copy(drawing = true, songMs = 0, level = it.line.at(0), saved = null) }
        tools.gear.pulse(FilmPulse({ motion }, { tools.ear.heardMs }) { _state.value.level })
        job = viewModelScope.launch {
            val piece = withContext(io) { whole.fitted((range.lengthMs * PcmReader.RATE / 1000).toInt(), around = false).faded() }
            play { end -> tools.ear.play(piece, voice, 0, { _state.value.level }, null, end) }
            drawn()
        }
    }

    private fun drawn() {
        val w = writer
        val s = _state.value
        val until = if (tools.ear.heardMs in 1 until range.lengthMs) tools.ear.heardMs else range.lengthMs
        if (w != null && until > wroteFrom) {
            before = s.line
            changed()
            _state.update { it.copy(line = s.line.redone(w.line(), wroteFrom, until), canReturn = true) }
        }
        review()
    }

    /** The line before. */
    fun giveBack() {
        val b = before ?: return
        before = null
        changed()
        _state.update { it.copy(line = b, canReturn = false) }
        review()
    }

    fun quieter(on: Boolean) {
        if (_state.value.quieter == null) return
        changed()
        _state.update { it.copy(quieter = on) }
        review()
    }

    /** The slider is under the finger. */
    fun level(level: Float) {
        val s = _state.value
        val v = level.coerceIn(0f, 1f)
        val ms = tools.ear.heardMs
        when {
            s.step == FilmUi.Step.FILM -> writer?.at(ms.coerceAtLeast(0), v)
            s.drawing -> writer?.at(ms.coerceIn(0, range.lengthMs), v) ?: run { wroteFrom = ms.coerceIn(0, range.lengthMs); writer = VolumeLine.Writer(v, wroteFrom) }
            // before the song has begun it begins like this
            s.step == FilmUi.Step.COUNT -> writer = VolumeLine.Writer(v)
        }
        _state.update { it.copy(level = v) }
    }

    /** Films anew: what there was is gone. */
    fun again() {
        if (ask.own != null) return
        job?.cancel()
        val old = raw
        raw = null
        tools.gear.cut()
        deaf()
        tools.ear.stop()
        tools.gear.pulse(null)
        tools.gear.show(null)
        old?.delete()
        changed()
        own = null; voice = null; before = null; writer = null; range = ask.range
        _state.update { FilmUi(FilmUi.Step.READY, look = held, front = it.front, mic = it.mic, timer = it.timer, level = if (it.mic) WITH_VOICE else 1f, lengthMs = ask.range.lengthMs, recording = it.recording, hears = tools.hears()) }
        style()
    }

    /** The screen is left, a call has come: what is filmed stays. */
    fun leave() {
        away = true
        when (_state.value.step) {
            FilmUi.Step.COUNT -> again()
            FilmUi.Step.FILM -> { byHand = false; tools.gear.cut() }
            FilmUi.Step.REVIEW -> { job?.cancel(); tools.ear.stop(); if (_state.value.drawing) drawn().also { job?.cancel(); tools.ear.stop() } }
            else -> Unit
        }
    }
    private var away = false

    fun back() {
        if (!away) return
        away = false
        if (_state.value.step == FilmUi.Step.REVIEW) review()
    }

    /** The file is not up to date any more. */
    private fun changed() {
        ready?.takeIf { !sent }?.let(tools.files::delete)
        ready = null
        sent = false
        _state.update { it.copy(saved = null, problem = null) }
    }

    fun send() = make { onFile(it); sent = true }
    fun toGallery() = make { f -> viewModelScope.launch { val ok = withContext(io) { tools.gallery(f) }; _state.update { it.copy(saved = ok) } } }

    private fun make(then: (File) -> Unit) {
        val s = _state.value
        val video = own ?: return
        if (s.step != FilmUi.Step.REVIEW || s.drawing) return
        ready?.let { return then(it) }
        job?.cancel()
        tools.ear.stop()
        tools.gear.pulse(null)
        _state.update { it.copy(step = FilmUi.Step.WORK, percent = 0, problem = null) }
        tools.work.percent.value = 0
        tools.work.cancel = ::cancel
        tools.stayAlive()
        job = viewModelScope.launch {
            val alive = coroutineContext
            var file: File? = null
            var problem: ClipProblem? = null
            try {
                file = withContext(io) {
                    tools.works.video(
                        ClipOrder(ask.rec, range, ClipStyle(ClipScene(s.look), ask.night, tools.palette()), ask.words, video, ask.shift, if (voice == null) ClipSound.SONG else ClipSound.BOTH, voice = voice, line = line(s)),
                        { alive.isActive },
                    ) { part -> val p = (part * 100).toInt(); tools.work.percent.value = p; _state.update { it.copy(percent = p) } }
                }
            } catch (e: ClipException) {
                problem = e.problem
            } finally {
                tools.work.percent.value = null
                if (!isActive) file?.let(tools.files::delete)
            }
            ready = file
            _state.update { it.copy(problem = problem) }
            file?.let(then)
            if (!away) review() else _state.update { it.copy(step = FilmUi.Step.REVIEW) }
        }
    }

    fun cancel() {
        if (_state.value.step != FilmUi.Step.WORK) return
        DebugLog.i(ClipMaker.TAG, "сборка снятого отменена")
        review()
    }

    override fun onCleared() {
        job?.cancel()
        val old = raw
        raw = null
        tools.ear.stop()
        deaf()
        tools.gear.release()
        old?.delete()
        changed()
        super.onCleared()
    }

    companion object {
        const val WITH_VOICE = 0.3f
        /** with the way of the sound out of the phone it is a second; to the headphones it is longer */
        const val LEAD_MS = 850
        const val LEAD_BLUETOOTH_MS = 680
        val TIMERS = listOf(0, 3, 10)
        /** the silence before the song and the moment until the microphone is let go */
        private const val MIC_MORE_MS = 5_000L
        private const val SHAKE_MS = 200L
        private const val SHORTEST_MS = 1_000L
        private const val TICK_MS = 40L
        private const val PAUSE_MS = 500L

        internal fun factory(app: App, ask: FilmAsk, stage: () -> FilmStage): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val c = app.container
                FilmViewModel(
                    ask,
                    FilmTools(
                        c.clip.works, c.clip.files, PcmPlayer(app) { !ask.recording }, MicTake(app, DiskRoom(c.clip.files)), stage(), c.clip.work,
                        hears = { hears(app.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }) },
                        gallery = { ClipGallery.save(app, it) }, stayAlive = { ClipService.start(app) },
                        wantsMic = c.clip::wantsMic, keepMic = c.clip::keepMic, timer = c.clip::timer, keepTimer = c.clip::keepTimer, click = RecClick(app)::play,
                    ),
                )
            }
        }

        fun hears(types: List<Int>): Hears = when {
            types.any { it in listOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET) } -> Hears.WIRE
            types.any { it in listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_HEARING_AID, TYPE_BLE_HEADSET) } -> Hears.BLUETOOTH
            else -> Hears.SPEAKER
        }
        /** AudioDeviceInfo has it since Android 12 */
        private const val TYPE_BLE_HEADSET = 26
    }
}
