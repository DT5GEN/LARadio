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
import app.smradio.lyrics.PrefsRecOffsets
import app.smradio.playback.rec.Recording
import app.smradio.ui.AlongPlay
import app.smradio.ui.RecText
import app.smradio.ui.SendViewModel
import app.smradio.ui.ThemePalette
import app.smradio.ui.UiPalette
import java.io.File
import java.io.IOException
import java.nio.ShortBuffer
import kotlin.coroutines.coroutineContext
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
    val rec: Recording, val range: ClipRange, val theme: ClipTheme, val words: ClipWords, /** a song is being recorded from the air */ val recording: Boolean,
    val own: OwnMedia? = null, val shift: Shift = Shift(), val look: ClipLook = ClipLook.TALL,
    /** the lines of the text and when they are sung in the recording */ val lines: List<Pair<Long, String>> = emptyList(),
    /** the listener's own car in this look */ val mine: MyCar? = null,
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
    val theme: ClipTheme = ClipTheme.SUNSET,
    val mine: MyCar? = null,
    val front: Boolean = true,
    val mic: Boolean = false,
    /** without headphones: the song is heard in the room and taken out of the voice afterwards; false: it is only in the video */
    val aloud: Boolean = true,
    /** the lines of the song on the screen and in the video */
    val show: LineShow = LineShow.IN,
    /** something is sung in this piece, and it is known when */
    val sings: Boolean = false,
    /** the lines are known, if not in this piece */
    val hasLines: Boolean = false,
    /** null: not looked for yet */
    val text: RecText? = null,
    /** the recording is heard while its text is put right */
    val playing: Boolean = false,
    /** the slider */
    val level: Float = 1f,
    val line: VolumeLine = VolumeLine.FULL,
    /** there is a line before this one */
    val canReturn: Boolean = false,
    /** the line is being drawn anew; null: it is not */
    val draw: Draw? = null,
    /** the place of the video that was chosen: the line is drawn from there on; null: from the beginning */
    val pickMs: Long? = null,
    /** the song goes down under the words by itself; null: the voice has the song in it, or there is none */
    val quieter: Boolean? = null,
    val force: Quieter.Force = Quieter.Force.USUAL,
    /** the [line] with the song down under the words; null: it is not */
    val under: VolumeLine? = null,
    val hears: Hears = Hears.SPEAKER,
    val recording: Boolean = false,
    /** the video was not filmed here */
    val given: Boolean = false,
    val percent: Int = 0,
    val saved: Boolean? = null,
    /** the microphone was on, but there is no voice in the video */
    val voiceLost: VoiceLost? = null,
    /** how loud the voice is in the video; null: there is none */
    val voice: Float? = null,
    /** the song from the loudspeaker is still heard in the voice */
    val dirty: Dirty? = null,
    val problem: ClipProblem? = null,
) {
    enum class Step { /** the song is being read */ WAIT, READY, COUNT, FILM, /** the song is taken out of the voice */ CLEAN, REVIEW, WORK, /** the text is put right along the recording */ SYNC, /** a text is looked for */ FIND }

    enum class Draw { /** nothing plays yet: the first volume is set in peace */ WAIT, /** the second of silence */ LEAD, GO }
    val drawing: Boolean get() = draw != null

    /** while it is filmed the lines may be there for the singer only */
    val scene: ClipScene get() = ClipScene(look, words = sings && (show == LineShow.IN || show == LineShow.ME && step <= Step.FILM), theme = theme, mine = mine)

    /** without headphones and with the microphone the song may be heard or not */
    val mayBeAloud: Boolean get() = mic && hears == Hears.SPEAKER
}

enum class VoiceLost { /** another app has the microphone, or it is shut in the phone */ SHUT, /** where it belongs in the song is not known */ PLACE }

enum class Dirty { /** the listener did not wait */ GIVEN_UP, /** it did not come out well */ BADLY }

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
    /** aloud or not, as it was chosen last */
    val aloud: () -> Boolean = { true }, val keepAloud: (Boolean) -> Unit = {},
    val room: SoundRoom = SoundRoom.MEMORY,
    /** how much quieter under the words, as it was chosen last */
    val force: () -> Quieter.Force = { Quieter.Force.USUAL }, val keepForce: (Quieter.Force) -> Unit = {},
    /** the loudspeaker is turned up so far that it drowns the microphone beside it */
    val loud: () -> Boolean = { false },
    /** the lines of the song on the screen and in the video, as it was chosen last */
    val show: () -> LineShow = { LineShow.IN }, val keepShow: (LineShow) -> Unit = {},
    /** when the lines are sung in the recording, by what is kept now; null: as it was asked */
    val lines: ((Recording) -> List<Pair<Long, String>>)? = null,
    val text: (Recording) -> RecText = { RecText(null, null, null) },
)

/** Filming oneself in the frame along with a piece of a song, and the volume of the song in what is filmed (D-244, D-245). */
class FilmViewModel(private val ask: FilmAsk, private val tools: FilmTools, private val io: CoroutineDispatcher = Dispatchers.IO) : ViewModel() {
    private val _state = MutableStateFlow(FilmUi(step = FilmUi.Step.WAIT, look = ask.look, theme = ask.theme, mine = ask.mine, lengthMs = ask.range.lengthMs, recording = ask.recording, given = ask.own != null))
    val state: StateFlow<FilmUi> = _state.asStateFlow()

    /** the finger feels it: once for the beginning and every second of the timer, twice for the end */
    var onFeel: (times: Int) -> Unit = {}

    /** a file for another app is ready */
    var onFile: (File) -> Unit = {}

    private var song: Pcm? = null
    /** the lines of the song in this piece */
    @Volatile private var sung = SungLines(ask.lines, ask.range.startMs, ask.range.lengthMs)
    private var motion: SoundMotion? = null
    private var raw: File? = null
    private var own: OwnMedia? = null
    private var range = ask.range
    private var voice: Pcm? = null
    @Volatile private var voiceLevel = 1f
    /** what was played aloud and what the microphone heard, until the window is closed */
    private var heard: Heard? = null
    private class Heard(val played: ShortBuffer, val said: Said, /** by the clocks of Android */ val firstUs: Long, val lastUs: Long, val leadMs: Int, val hears: Hears)
    @Volatile private var cleaning = false
    private var before: VolumeLine? = null
    private var ready: File? = null
    private var sent = false
    private var job: Job? = null
    private var writer: VolumeLine.Writer? = null
    /** the slider writes from here on */
    private var place = 0L
    /** what plays has been begun here */
    private var start = 0L
    /** the last place of the song that was heard */
    private var lastMs = 0L
    /** the place of the video that is seen: it stands, or goes with the sound */
    @Volatile private var where: () -> Long = { 0 }

    /** where the pages of the text were opened from */
    private var from = FilmUi.Step.READY
    private val along = AlongPlay(tools.works, tools.ear, viewModelScope, io, {}) { on, problem -> _state.update { it.copy(playing = on, problem = problem) } }

    init {
        _state.update { it.copy(force = tools.force(), show = tools.show(), sings = sung.any, hasLines = ask.lines.any { l -> l.second.isNotBlank() }) }
        style()
        refresh()
        if (ask.own == null) { voice(tools.wantsMic()); _state.update { it.copy(timer = tools.timer(), aloud = tools.aloud()) } }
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
            _state.update { it.copy(line = VolumeLine.flat(ClipSound.BOTH.level), level = ClipSound.BOTH.level, voice = if (voice == null) null else 1f) }
            review()
        }
    }

    internal val gear: FilmGear get() = tools.gear

    private fun style() = tools.gear.style(ClipStyle(_state.value.scene, tools.palette()), ask.words)

    /** The text or its place in the recording is another one, or is read for the first time. */
    fun refresh() {
        viewModelScope.launch {
            val (lines, text) = withContext(io) { (tools.lines?.invoke(ask.rec) ?: ask.lines) to tools.text(ask.rec) }
            val before = known
            known = lines
            sung = SungLines(lines, ask.range.startMs, ask.range.lengthMs)
            if (before != lines && _state.value.step != FilmUi.Step.WORK) changed()
            _state.update { it.copy(sings = sung.any, hasLines = lines.any { l -> l.second.isNotBlank() }, text = text) }
            style()
        }
    }
    private var known = ask.lines

    /** The next choice; while there are no lines it is the way to put the text right or to find one. */
    fun words() {
        val s = _state.value
        if (s.step != FilmUi.Step.READY && s.step != FilmUi.Step.REVIEW) return
        val next = when {
            !s.sings -> LineShow.IN
            s.step == FilmUi.Step.REVIEW -> if (s.show == LineShow.IN) LineShow.OUT else LineShow.IN
            else -> LineShow.entries[(s.show.ordinal + 1) % LineShow.entries.size]
        }
        tools.keepShow(next)
        if (s.step == FilmUi.Step.REVIEW) changed()
        _state.update { it.copy(show = next) }
        style()
        if (!s.hasLines) { if (s.text?.timed == true) sync() else if (s.text?.song != null) page(FilmUi.Step.FIND) }
    }

    /** The recording is heard from where the piece begins; what is filmed waits. */
    fun sync() { if (page(FilmUi.Step.SYNC)) along.begin(ask.rec, ask.range.startMs) }

    private fun page(step: FilmUi.Step): Boolean {
        val s = _state.value
        if (s.step != FilmUi.Step.READY && s.step != FilmUi.Step.REVIEW || s.drawing) return false
        from = s.step
        job?.cancel()
        tools.ear.stop()
        tools.ear.muted = false
        tools.gear.pulse(null)
        DebugLog.i(ClipMaker.TAG, "текст со съёмки: $step")
        _state.update { it.copy(step = step, problem = null) }
        return true
    }

    fun placeMs(): Long = along.placeMs()
    fun alongPlay() = along.press(ask.rec)
    fun alongSeek(ms: Long) = along.seek(ask.rec, ms)

    /** Back to what is filmed, or is going to be. */
    fun pageBack() {
        if (_state.value.step != FilmUi.Step.SYNC && _state.value.step != FilmUi.Step.FIND) return
        along.stop()
        refresh()
        if (from == FilmUi.Step.REVIEW) review() else { _state.update { it.copy(step = FilmUi.Step.READY, problem = null) }; look(held) }
    }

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

    fun aloud(on: Boolean) { tools.keepAloud(on); _state.update { it.copy(aloud = on) } }

    /** The headphones are pulled out: the song must not break out into the room. */
    fun unplugged() {
        val s = _state.value
        if (s.hears != Hears.SPEAKER && (s.step == FilmUi.Step.COUNT || s.step == FilmUi.Step.FILM)) tools.ear.muted = true
    }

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
    private var played: ShortBuffer? = null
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
        val silent = _state.value.let { it.mic && hears == Hears.SPEAKER && !it.aloud }
        // the song is in the room and in the microphone
        val aloud = mic && !silent && hears == Hears.SPEAKER
        // a Bluetooth loudspeaker cannot be told from headphones: what the microphone has heard will tell
        val catches = mic && !silent && hears != Hears.WIRE
        val lead = if (hears == Hears.BLUETOOTH) LEAD_BLUETOOTH_MS else LEAD_MS
        val timer = _state.value.timer
        heard = null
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
            val keep = if (catches) withContext(io) { try { tools.room.take(s.frames + s.rate * (lead + PLAYED_MORE_MS) / 1000) } catch (e: IOException) { DebugLog.w(ClipMaker.TAG, "что играет, писать некуда: ${e.message}"); null } } else null
            played = keep
            // only the loudspeaker drowns the microphone; a shout must not touch the song in the headphones
            val beside = aloud && keep != null
            if (mic) { val old = micJob; micJob = launch(io) { old?.join(); tools.mic.start(ask.range.lengthMs + MIC_MORE_MS, raw = beside) { if (beside) { DebugLog.i(ClipMaker.TAG, "микрофон перегружен, играю тише"); tools.ear.softer() } } } }
            tools.ear.muted = silent
            tools.gear.pulse(FilmPulse({ motion }, { tools.ear.heardMs }, { sung }) { _state.value.level })
            tools.gear.film(file, ask.range.lengthMs, tools.ear::songUs) { got -> viewModelScope.launch { filmed(file, got, mic, hears, aloud) } }
            tools.ear.play(s, null, lead, { _state.value.level }, keep) { tools.gear.cut() }
            if (beside && tools.loud()) tools.ear.softer()
            DebugLog.i(ClipMaker.TAG, "съёмка: ${ask.range.lengthMs / 1000} с, ${_state.value.look}, ${if (_state.value.front) "передняя" else "задняя"} камера, микрофон ${if (mic) "включён" else "выключен"}, звук: $hears${if (silent) ", не вслух" else ""}")
            while (true) {
                delay(TICK_MS)
                val ms = tools.ear.heardMs
                if (ms > 0) _state.update { if (it.step == FilmUi.Step.COUNT || it.step == FilmUi.Step.FILM) it.copy(step = FilmUi.Step.FILM, songMs = ms) else it }
            }
        }
    }

    private suspend fun filmed(file: File, got: OwnMedia?, mic: Boolean, hears: Hears, aloud: Boolean) {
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
            val sounded = played
            if (sounded == null) {
                lay(said.samples, firstUs, lastUs)
                // there was no place for what was played: the song stays in it, and there is nothing to take it out with
                if (aloud) _state.update { it.copy(dirty = Dirty.BADLY) }
            } else {
                heard = Heard(sounded, said, firstUs, lastUs, if (hears == Hears.BLUETOOTH) LEAD_BLUETOOTH_MS else LEAD_MS, hears)
                clean()
                if (file != raw) return
            }
        }
        played = null
        val line = writer?.line() ?: VolumeLine.FULL
        writer = null
        _state.update { it.copy(line = line, level = line.at(0), voiceLost = lost, voice = if (voice == null) null else voiceLevel, quieter = if (voice != null && it.dirty == null) false else null) }
        review()
    }

    private suspend fun lay(said: ShortBuffer, firstUs: Long, lastUs: Long, left: FloatArray? = null) {
        voice = withContext(io) { VoiceTake.placed(said, PcmReader.RATE, firstUs, lastUs, (range.lengthMs * PcmReader.RATE / 1000).toInt(), left) }
    }

    /** Takes the song out of the voice, if it is in there. */
    private suspend fun clean() {
        val h = heard ?: return
        val rate = PcmReader.RATE
        val size = h.said.samples.limit()
        cleaning = true
        // what was filmed is seen meanwhile
        tools.gear.show(own, ask.shift)
        _state.update { it.copy(step = FilmUi.Step.CLEAN, percent = 0, dirty = null) }
        style()
        val began = System.nanoTime()
        val alive = coroutineContext
        // where the sample 0 of the microphone is in what was played
        val delay = -(h.firstUs / 1e6 + h.leadMs / 1e3) * rate
        val c = withContext(io) {
            try {
                CleanVoice.of(h.played, h.said.samples, rate, delay, tools.room, aloud = h.hears == Hears.SPEAKER) { part -> _state.update { it.copy(percent = (part * 100).toInt()) }; cleaning && alive.isActive }
            } catch (e: IOException) {
                DebugLog.w(ClipMaker.TAG, "голос не очищен: ${e.message}")
                null
            }
        }
        val dirty = when {
            c == null -> Dirty.GIVEN_UP
            c.found && c.lessDb < ENOUGH_DB -> Dirty.BADLY
            else -> null
        }
        cleaning = false
        val p = c?.paced
        if (p == null) {
            DebugLog.i(ClipMaker.TAG, if (c == null) "очистка голоса прервана" else "песни в голосе не слышно, голос оставлен как есть")
            lay(h.said.samples, h.firstUs, h.lastUs)
        } else {
            DebugLog.i(ClipMaker.TAG, "голос очищен: песня слабее на %.1f дБ, ход %.2f млн⁻¹${if (p.sure) "" else " (коротко, не измерен)"}, сдвиг %.0f отсчётов (по часам Android %.0f), окон ${p.used} из ${p.of}, ${(System.nanoTime() - began) / 1_000_000} мс на ${size / rate} с".format(java.util.Locale.ROOT, c.lessDb, p.pace * 1e6, p.delay, delay))
            // the microphone itself has said where the song was: that is more exact than the clocks
            fun place(n: Int) = ((n - p.delay - p.pace * n + WAY) / rate * 1e6 - h.leadMs * 1e3).toLong()
            if (p.used > 0) lay(c.samples, place(0), place(size), c.left) else lay(c.samples, h.firstUs, h.lastUs, c.left)
        }
        _state.update { it.copy(dirty = dirty) }
    }

    /** Not waited for, but now the song shall go out of the voice after all. */
    fun cleanAgain() {
        if (_state.value.step != FilmUi.Step.REVIEW || _state.value.dirty != Dirty.GIVEN_UP) return
        job?.cancel()
        tools.ear.stop()
        changed()
        val file = raw
        viewModelScope.launch {
            clean()
            if (file != raw) return@launch
            _state.update { it.copy(quieter = if (it.dirty == null) false else null) }
            review()
        }
    }

    /** How loud the voice is; it is heard at once. */
    fun voice(level: Float) {
        if (_state.value.voice == null) return
        voiceLevel = level.coerceIn(0f, 1f)
        changed()
        _state.update { it.copy(voice = voiceLevel) }
    }

    /** What the song's volume is in the end. */
    private fun line(s: FilmUi) = voice?.takeIf { s.quieter == true && voiceLevel > 0 }?.let { Quieter.under(it, s.line, s.force) } ?: s.line

    private fun stands(ms: Long) { where = { ms } }

    /** The video goes around with its sound until something is chosen; [from]: the first time from there on. [fresh]: the video is opened anew, it may be another one or the screen was away. */
    private fun review(from: Long = 0, fresh: Boolean = true) {
        job?.cancel()
        tools.ear.stop()
        writer = null
        tools.ear.muted = false
        stands(from)
        if (fresh) tools.gear.show(own, ask.shift)
        _state.update { it.copy(step = FilmUi.Step.REVIEW, draw = null, lengthMs = range.lengthMs, songMs = from) }
        style()
        // nobody looks at it
        if (away) return
        job = viewModelScope.launch {
            val alive = coroutineContext
            val whole = song ?: return@launch
            val s = _state.value
            val line = withContext(io) { line(s) }
            _state.update { it.copy(under = line.takeIf { _ -> it.quieter == true }) }
            tools.gear.pulse(FilmPulse({ motion }, { where() }, { sung }, line::at))
            var at = from
            while (alive.isActive) {
                val mix = withContext(io) { ClipMix.of(cut(whole).from(at), line.from(at), voice?.from(at)?.led { voiceLevel }) }
                play(at) { end -> tools.ear.play(mix, end) }
                if (tools.ear.taken) break
                at = 0
                stands(0)
                delay(PAUSE_MS)
            }
        }
    }

    /** The song as long as the video. */
    private fun cut(whole: Pcm): Pcm = whole.fitted((range.lengthMs * PcmReader.RATE / 1000).toInt(), around = false).faded()

    /** Until the song is over; what is begun plays [from] a place of it on. */
    private suspend fun play(from: Long, begin: (() -> Unit) -> Unit) {
        var over = false
        start = from
        lastMs = from
        begin { over = true }
        where = { from + tools.ear.heardMs.coerceAtLeast(0) }
        while (!over) {
            delay(TICK_MS)
            val heard = tools.ear.heardMs
            if (over || heard <= 0) continue
            lastMs = (from + heard).coerceAtMost(range.lengthMs)
            _state.update { it.copy(songMs = lastMs, draw = if (it.draw == FilmUi.Draw.LEAD) FilmUi.Draw.GO else it.draw) }
        }
    }

    /** "Volume": first the slider is put where it shall begin, nothing plays until [begin]. While it is drawn: enough, the rest stays as it was. */
    fun draw() {
        val s = _state.value
        if (s.step != FilmUi.Step.REVIEW || s.draw == FilmUi.Draw.WAIT) return
        if (s.drawing) return drawn(over = false)
        if (song == null) return
        _state.update { it.copy(saved = null, level = it.line.at(it.pickMs ?: 0)) }
        waits()
    }

    private fun waits() {
        job?.cancel()
        tools.ear.stop()
        writer = null
        place = _state.value.pickMs ?: 0
        start = (place - BEFORE_MS).coerceAtLeast(0)
        stands(start)
        DebugLog.i(ClipMaker.TAG, "громкость: жду начала, с $place мс")
        _state.update { it.copy(draw = FilmUi.Draw.WAIT, songMs = start) }
        // the old line until the place, then the slider
        tools.gear.pulse(FilmPulse({ motion }, { where() }, { sung }, ::led))
    }

    /** How loud the song is at [ms] of the video while its line is drawn. */
    private fun led(ms: Long): Float = _state.value.let { if (ms < place) it.line.at(ms) else it.level }

    /** The slider is where it shall begin: a second of silence, then the song and the video together. */
    fun begin() {
        val whole = song ?: return
        if (_state.value.draw != FilmUi.Draw.WAIT) return
        job?.cancel()
        val from = start
        writer = VolumeLine.Writer(_state.value.level, place)
        _state.update { it.copy(draw = FilmUi.Draw.LEAD) }
        onFeel(1)
        DebugLog.i(ClipMaker.TAG, "громкость: веду с $place мс, звучит с $from мс, начало ${(_state.value.level * 100).toInt()} %")
        job = viewModelScope.launch {
            val (piece, said) = withContext(io) { cut(whole).from(from) to voice?.from(from)?.led { voiceLevel } }
            play(from) { end -> tools.ear.play(piece, said, if (tools.hears() == Hears.BLUETOOTH) LEAD_BLUETOOTH_MS else LEAD_MS, { led(from + it) }, null, end) }
            drawn(over = true)
        }
    }

    /** "Anew": this try is thrown away, the slider stays where it is. */
    fun anew() {
        val d = _state.value.draw
        if (d != FilmUi.Draw.LEAD && d != FilmUi.Draw.GO) return
        DebugLog.i(ClipMaker.TAG, "громкость: сначала")
        waits()
    }

    /** "Cancel": the line is as it was. */
    fun undraw() {
        if (!_state.value.drawing) return
        DebugLog.i(ClipMaker.TAG, "громкость: отмена")
        review(_state.value.pickMs ?: 0, fresh = false)
    }

    private fun drawn(over: Boolean) {
        val w = writer
        val s = _state.value
        val until = when {
            !over -> start + tools.ear.heardMs.coerceAtLeast(0)
            // another app has taken the sound in the middle
            tools.ear.taken -> lastMs
            else -> range.lengthMs
        }.coerceAtMost(range.lengthMs)
        val wrote = w != null && until > place
        DebugLog.i(ClipMaker.TAG, if (wrote) "громкость: готово, $place–$until мс" else "громкость: до места не дошло, линия прежняя")
        if (wrote) {
            before = s.line
            changed()
            _state.update { it.copy(line = s.line.redone(w!!.line(), place, until), canReturn = true, pickMs = null) }
        }
        review(fresh = false)
    }

    /** A finger on the line: the video goes there and waits for [picked]. */
    fun pick(ms: Long) {
        val s = _state.value
        if (s.step != FilmUi.Step.REVIEW || s.drawing) return
        job?.cancel()
        tools.ear.stop()
        val at = ms.coerceIn(0, (range.lengthMs - LEAST_LEFT_MS).coerceAtLeast(0))
        stands(at)
        _state.update { it.copy(pickMs = at, songMs = at) }
    }

    /** The finger is lifted: it plays on from there. */
    fun picked() {
        val s = _state.value
        if (s.step != FilmUi.Step.REVIEW || s.drawing) return
        val at = s.pickMs ?: return
        DebugLog.i(ClipMaker.TAG, "громкость: выбрано место $at мс")
        review(at, fresh = false)
    }

    /** The video and its sound from the first picture; no place is chosen any more. */
    fun fromStart() {
        val s = _state.value
        if (s.step != FilmUi.Step.REVIEW || s.drawing) return
        _state.update { it.copy(pickMs = null) }
        review(fresh = false)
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

    /** How much quieter; it is heard at once. */
    fun force(force: Quieter.Force) {
        tools.keepForce(force)
        if (_state.value.force == force) return
        changed()
        _state.update { it.copy(force = force) }
        review()
    }

    /** The slider is under the finger. */
    fun level(level: Float) {
        val s = _state.value
        val v = level.coerceIn(0f, 1f)
        val ms = tools.ear.heardMs
        when {
            s.step == FilmUi.Step.FILM -> writer?.at(ms.coerceAtLeast(0), v)
            // before the place is reached it begins there like this
            s.drawing -> writer?.at((start + ms).coerceIn(place, range.lengthMs), v)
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
        own = null; voice = null; heard = null; played = null; voiceLevel = 1f; cleaning = false; before = null; writer = null; range = ask.range
        _state.update { FilmUi(FilmUi.Step.READY, look = held, theme = ask.theme, mine = ask.mine, front = it.front, mic = it.mic, aloud = it.aloud, timer = it.timer, force = it.force, level = if (it.mic) WITH_VOICE else 1f, lengthMs = ask.range.lengthMs, recording = it.recording, hears = tools.hears(), show = it.show, sings = it.sings, hasLines = it.hasLines, text = it.text) }
        style()
    }

    /** The screen is left, a call has come: what is filmed stays. */
    fun leave() {
        away = true
        tools.gear.seen(false)
        when (_state.value.step) {
            FilmUi.Step.COUNT -> again()
            FilmUi.Step.FILM -> { byHand = false; tools.gear.cut() }
            FilmUi.Step.REVIEW -> if (_state.value.drawing) drawn(over = false) else { job?.cancel(); tools.ear.stop() }
            FilmUi.Step.SYNC -> along.stop()
            else -> Unit
        }
    }
    private var away = false

    fun back() {
        if (!away) return
        away = false
        tools.gear.seen(true)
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
        val loud = voiceLevel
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
                        ClipOrder(ask.rec, range, ClipStyle(s.scene, tools.palette()), ask.words, video, ask.shift, if (voice == null) ClipSound.SONG else ClipSound.BOTH, voice = voice?.led { loud }, line = line(s), sung = if (s.scene.words) sung else SungLines.NONE),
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
        if (_state.value.step == FilmUi.Step.CLEAN) { cleaning = false; return }
        if (_state.value.step != FilmUi.Step.WORK) return
        DebugLog.i(ClipMaker.TAG, "сборка снятого отменена")
        review()
    }

    override fun onCleared() {
        job?.cancel()
        along.stop()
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
        /** weaker by less than this the song is heard in the voice */
        const val ENOUGH_DB = 10.0
        /** samples: from the loudspeaker to the microphone of the same phone it is a hand's length and a half */
        private const val WAY = 40
        /** with the way of the sound out of the phone it is a second; to the headphones it is longer */
        const val LEAD_MS = 850
        const val LEAD_BLUETOOTH_MS = 680
        val TIMERS = listOf(0, 3, 10)
        /** the silence before the song and the moment until the microphone is let go */
        private const val MIC_MORE_MS = 5_000L
        private const val PLAYED_MORE_MS = 1_000
        private const val SHAKE_MS = 200L
        private const val SHORTEST_MS = 1_000L
        private const val TICK_MS = 40L
        private const val PAUSE_MS = 500L
        /** so much is heard before the place from which the line is drawn */
        const val BEFORE_MS = 2_000L
        /** at the very end there is nothing to draw */
        private const val LEAST_LEFT_MS = 500L

        internal fun factory(app: App, ask: FilmAsk, stage: () -> FilmStage): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val c = app.container
                FilmViewModel(
                    ask,
                    FilmTools(
                        c.clip.works, c.clip.files, PcmPlayer(app) { !ask.recording }, MicTake(app, DiskRoom(c.clip.files)), stage(), c.clip.work,
                        hears = { hears(app.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }) },
                        gallery = { ClipGallery.save(app, it) }, stayAlive = { ClipService.start(app) },
                        wantsMic = c.clip::wantsMic, keepMic = c.clip::keepMic, timer = c.clip::timer, keepTimer = c.clip::keepTimer, click = RecClick(app)::play, aloud = c.clip::aloud, keepAloud = c.clip::keepAloud, force = c.clip::force, keepForce = c.clip::keepForce, room = DiskRoom(c.clip.files), loud = { loud(app) },
                        show = c.clip::show, keepShow = c.clip::keepShow,
                        lines = { r -> SendViewModel.linesOf(r, c.songs.savedLyrics.items.value, PrefsRecOffsets(app).all()[r.id]) },
                        text = { r -> SendViewModel.textOf(r, c.songs.savedLyrics.items.value, PrefsRecOffsets(app).all()[r.id]) },
                    ),
                )
            }
        }

        /** from here on the first notes of a song drown the microphone, by what was measured (D-251) */
        internal fun loud(context: android.content.Context): Boolean = context.getSystemService(AudioManager::class.java).let { it.getStreamVolume(AudioManager.STREAM_MUSIC) >= it.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 0.7f }

        fun hears(types: List<Int>): Hears = when {
            types.any { it in listOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET) } -> Hears.WIRE
            types.any { it in listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_HEARING_AID, TYPE_BLE_HEADSET) } -> Hears.BLUETOOTH
            else -> Hears.SPEAKER
        }
        /** AudioDeviceInfo has it since Android 12 */
        private const val TYPE_BLE_HEADSET = 26
    }
}
