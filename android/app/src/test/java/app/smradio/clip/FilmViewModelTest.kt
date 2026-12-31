package app.smradio.clip

import app.smradio.lyrics.Song
import app.smradio.ui.RecText
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.LrcLine
import android.media.AudioDeviceInfo
import android.net.Uri
import app.smradio.playback.rec.Recording
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ShortBuffer

/** Filming along with a song: the count, the slider, what stays when it is broken off (D-244, D-245). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class FilmViewModelTest {
    @get:Rule val folder = TemporaryFolder()
    private val main = StandardTestDispatcher()
    private val rec = Recording(id = "1", uri = "content://x/1", fileName = "a.mp3", title = "Song", timeMs = 0, durationSec = 180, sizeBytes = 1)
    private val rate = PcmReader.RATE

    /** plays by the clock of the test */
    private inner class Ear : ClipEar {
        override var muted = false
        var begun = 0L
        var length = 0L
        var lead = 0
        var playing = false
        var clock = true
        var plays = 0
        var end: () -> Unit = {}
        var level: (Long) -> Float = { 1f }
        var keep: ShortBuffer? = null
        var mutedAtStart = false
        var soft = 0
        override fun softer() { soft++ }
        override fun play(song: Pcm, voice: Pcm?, leadMs: Int, level: (Long) -> Float, keep: java.nio.ShortBuffer?, onEnd: () -> Unit) {
            begun = main.scheduler.currentTime; length = song.ms; lead = leadMs; playing = true; end = onEnd; this.level = level; plays++; mutedAtStart = muted
            if (keep != null) this.keep = keep
            if (keep != null) for (i in 0 until minOf(keep.limit() - rate * lead / 1000, song.frames)) keep.put(rate * lead / 1000 + i, noise(i))
        }
        override fun stop() { playing = false }
        override val heardMs: Long get() {
            if (!playing) return 0
            val ms = main.scheduler.currentTime - begun - lead
            if (ms >= length) { playing = false; end() }
            return ms
        }
        /** known also after the end, as with the real one */
        override fun songUs(nanos: Long): Long? = if (plays == 0 || !clock) null else nanos / 1000 - (begun + lead) * 1000
    }

    private inner class Mic : ClipMic {
        override var allowed = true
        var on = false
        /** what it hears; null: it did not open */
        var hears: ShortArray? = ShortArray(rate * 3) { 5_000 }
        var since = 0L
        var most = 0L
        var raw = false
        var onEdge: () -> Unit = {}
        override fun start(mostMs: Long, raw: Boolean, onEdge: () -> Unit) { on = true; most = mostMs; this.raw = raw; this.onEdge = onEdge; since = main.scheduler.currentTime * 1_000_000 }
        override fun stop(): Said? = if (!on) null else { on = false; hears?.let { Said(ShortBuffer.wrap(it), since, since + it.size * 1_000_000_000L / rate) } }
    }

    /** a song that is never the same */
    private val noises = java.util.Random(1).let { r -> ShortArray(65_536) { (r.nextGaussian() * 4_000).toInt().coerceIn(-32_000, 32_000).toShort() } }
    private fun noise(i: Int): Short = noises[(i + i / 65_536 * 777) and 65_535]
    /** what the microphone hears of it from the loudspeaker, and two words over it */
    private fun echo(seconds: Int, lead: Int) = ShortArray(rate * seconds) { val i = it - rate * lead / 1000 - 500; val t = it / rate.toDouble(); ((if (i < 0) 0 else noise(i) / 2) + (if (t % 3 > 2) kotlin.math.sin(it * 0.05) * 3_000 * kotlin.math.abs(kotlin.math.sin(t * 12)) else 0.0)).toInt().toShort() }

    private inner class Gear : FilmGear {
        val looks = mutableListOf<ClipLook>()
        /** there is room for the words on the screen */
        var words = false
        var pulse: FilmPulse? = null
        /** the line that is seen */
        fun sung(): String? = pulse?.takeIf { words }?.let { p -> p.sung().at(p.songMs()).lastOrNull()?.card?.let { it.sung ?: "… " + it.next.first() } }
        var shown: OwnMedia? = null
        var filming: Pair<File, (OwnMedia?) -> Unit>? = null
        var released = false
        var seen = true
        override fun seen(on: Boolean) { seen = on }
        override fun style(style: ClipStyle, words: ClipWords) { looks += style.scene.look; this.words = style.scene.words }
        override fun pulse(pulse: FilmPulse?) { this.pulse = pulse }
        override fun film(file: File, lengthMs: Long, songUs: (Long) -> Long?, onEnd: (OwnMedia?) -> Unit) { file.writeText("x"); filming = file to onEnd }
        override fun cut() { val (file, end) = filming ?: return; filming = null; val ms = (ear.songUs(main.scheduler.currentTime * 1_000_000) ?: 0) / 1000; end(if (ms > 0) OwnMedia(Uri.fromFile(file), false, 720, 1248, durationMs = ms) else null) }
        override fun show(own: OwnMedia?, shift: Shift) { shown = own }
        override fun release() { released = true }
    }

    private inner class Works : ClipWorks {
        val orders = mutableListOf<ClipOrder>()
        override fun loudness(rec: Recording, columns: Int, alive: () -> Boolean, onPart: (FloatArray) -> Unit) = FloatArray(columns)
        override fun piece(rec: Recording, range: ClipRange, alive: () -> Boolean) = Pcm(rate, ShortArray((range.lengthMs * rate / 1000).toInt() * 2) { 1_000 })
        override fun sound(rec: Recording, range: ClipRange, alive: () -> Boolean): File? = null
        override fun voice(own: OwnMedia, ms: Long, alive: () -> Boolean) = Pcm.silence(rate, ms)
        override fun video(order: ClipOrder, alive: () -> Boolean, onPart: (Float) -> Unit): File { orders += order; return files.done("a.mp4").apply { writeText("x") } }
    }

    private val files by lazy { ClipFiles(folder.root) { free } }
    private var free = 1_000_000_000L
    private val ear = Ear()
    private val mic = Mic()
    private val gear = Gear()
    private val works = Works()
    private var hears = Hears.WIRE
    private val sent = mutableListOf<File>()
    /** the choice that is remembered */
    private var chosen = false
    private var timer = 3
    private val told = mutableListOf<String>()
    private var aloud = true
    /** no place on the disk for what is played */
    private var full = false
    private var force = Quieter.Force.USUAL
    private var show = LineShow.IN
    private var lines = listOf(0L to "long ago", 60_000L to "first words", 63_000L to "second words")
    private var text = RecText(Song("Somebody", "Song"), Lyrics(listOf(LrcLine(0, "long ago")), null, false), 0)
    /** the phone is turned up */
    private var loud = false

    private fun model(own: OwnMedia? = null) = FilmViewModel(
        FilmAsk(rec, ClipRange(60_000, 10_000), ClipTheme.SNOW, ClipWords("Song", null, null, "KJLH", "air"), recording = false, own = own, lines = lines),
        FilmTools(works, files, ear, mic, gear, ClipWork(), { hears }, { true }, {}, wantsMic = { chosen }, keepMic = { chosen = it }, timer = { timer }, keepTimer = { timer = it }, aloud = { aloud }, keepAloud = { aloud = it }, loud = { loud }, force = { force }, keepForce = { force = it }, show = { show }, keepShow = { show = it }, lines = { lines }, text = { text }, room = { n -> if (full) throw java.io.IOException("full") else ShortBuffer.allocate(n) }, click = { told += "click" + if (mic.on) " into the microphone" else "" }), main,
    ).apply { onFile = { sent += it }; onFeel = { told += "feel $it" }; models += this }

    /** whatever happens the models come to their end: they play around without one, and the test would never be over */
    private val models = mutableListOf<FilmViewModel>()
    private fun filming(what: suspend TestScope.() -> Unit) = runTest(main) { try { what() } finally { models.forEach { it.over() } } }

    private fun TestScope.pass(ms: Long) { testScheduler.advanceTimeBy(ms); runCurrent() }
    private fun left() = folder.root.walk().filter { it.isFile }.toList()
    /** a view model at the end of its life */
    private fun FilmViewModel.over() = FilmViewModel::class.java.getDeclaredMethod("onCleared").apply { isAccessible = true }.invoke(this)

    @Before fun before() = Dispatchers.setMain(main)
    @After fun after() = Dispatchers.resetMain()

    @Test fun `it begins a second after the touch, the key is felt and heard before`() = filming {
        timer = 0; chosen = true
        val vm = model(); runCurrent()
        vm.press(); runCurrent()
        assertEquals(listOf("click", "feel 1"), told)
        assertEquals(FilmUi.Step.COUNT, vm.state.value.step)
        assertEquals("no digits", 0, vm.state.value.count)
        assertNotNull("everything is on in the first moment", gear.filming)
        assertTrue(mic.on && ear.playing)
        pass(950)
        assertEquals(FilmUi.Step.FILM, vm.state.value.step)
        told.clear()
        pass(3_900); vm.press()
        assertEquals("felt at once", listOf("feel 2"), told)
        pass(100)
        assertEquals("heard when the microphone is off", listOf("feel 2", "click"), told)
        assertTrue("without the shake of the finger: ${vm.state.value.lengthMs}", vm.state.value.lengthMs in 3_750..3_850)
    }

    @Test fun `filmed to the end nothing is cut off, the sign is the same`() = filming {
        timer = 0
        val vm = model(); runCurrent()
        vm.press(); runCurrent(); told.clear(); pass(12_000)
        assertEquals(FilmUi.Step.REVIEW, vm.state.value.step)
        assertEquals(listOf("feel 2", "click"), told)
        assertEquals(10_000, vm.state.value.lengthMs)
    }

    @Test fun `touched again in the first second it is called off`() = filming {
        timer = 0; chosen = true
        val vm = model(); runCurrent()
        vm.press(); pass(500); vm.press(); pass(3_000)
        assertEquals(FilmUi.Step.READY, vm.state.value.step)
        assertFalse("the microphone is let go", mic.on)
        assertFalse(ear.playing)
        assertEquals(emptyList<File>(), left())
    }

    @Test fun `the timer is chosen around and remembered, every second of it is felt`() = filming {
        timer = 0
        val vm = model(); runCurrent()
        vm.timer(); assertEquals(3, timer)
        vm.timer(); assertEquals(10, timer)
        vm.press(); pass(8_500)
        assertEquals(2, vm.state.value.count)
        assertEquals(9, told.count { it == "feel 1" })
        assertNull("the microphone and the camera wait", gear.filming)
        vm.press(); pass(100)
        assertEquals(10, vm.state.value.timer)
        vm.timer(); assertEquals(0, timer)
    }

    @Test fun `a call makes no noise`() = filming {
        timer = 0
        val vm = model(); runCurrent()
        vm.press(); pass(4_000); told.clear(); vm.leave(); pass(100)
        assertEquals(FilmUi.Step.REVIEW, vm.state.value.step)
        assertEquals(emptyList<String>(), told)
    }

    @Test fun `with the timer three seconds of counting, then the song, then what came of it`() = filming {
        val vm = model(); runCurrent()
        assertEquals(FilmUi.Step.READY, vm.state.value.step)
        vm.press(); runCurrent()
        assertEquals(3, vm.state.value.count)
        pass(2_050)
        assertEquals(1, vm.state.value.count)
        assertNotNull("everything is on before the first sound", gear.filming)
        pass(1_100)
        assertEquals(FilmUi.Step.FILM, vm.state.value.step)
        pass(4_000)
        vm.press(); pass(100)
        assertEquals(FilmUi.Step.REVIEW, vm.state.value.step)
        assertTrue("${vm.state.value.lengthMs}", vm.state.value.lengthMs in 4_000..4_300)
        assertNotNull(gear.shown)
        assertTrue("it plays by itself", ear.playing)
        vm.over()
        assertTrue(gear.released)
        assertEquals("nothing stays behind", emptyList<File>(), left())
    }

    @Test fun `pressed while it counts, nothing was filmed`() = filming {
        val vm = model(); runCurrent()
        vm.press(); pass(2_500)
        vm.press(); pass(3_000)
        assertEquals(FilmUi.Step.READY, vm.state.value.step)
        assertFalse(ear.playing)
        assertEquals(emptyList<File>(), left())
        vm.over()
    }

    @Test fun `the slider while filming goes into the video`() = filming {
        val vm = model(); runCurrent()
        vm.mic(true)
        assertEquals("with a voice the song begins quieter", 0.3f, vm.state.value.level)
        vm.level(0.5f)
        vm.press(); pass(3_000)
        assertTrue(mic.on)
        pass(2_000); vm.level(1f); assertEquals(1f, ear.level(0))
        pass(3_000); vm.press(); pass(100)
        val line = vm.state.value.line
        assertEquals(0.5f, line.at(1_000), 0.01f)
        assertEquals(1f, line.at(3_000), 0.01f)
        vm.send(); pass(100)
        val order = works.orders.single()
        assertEquals(line, order.line)
        assertNotNull("the voice goes along", order.voice)
        assertEquals(1, sent.size)
        vm.over()
        assertEquals("only what was handed over is left", sent, left())
    }

    @Test fun `filmed to the very end of the piece, the voice is not lost`() = filming {
        val vm = model(); runCurrent()
        vm.mic(true); vm.press(); pass(14_000)
        assertEquals(FilmUi.Step.REVIEW, vm.state.value.step)
        assertNull(vm.state.value.voiceLost)
        vm.send(); pass(100)
        assertNotNull(works.orders.single().voice)
    }

    @Test fun `a voice that is not there is told about`() = filming {
        for ((what, lost) in listOf<Pair<() -> Unit, VoiceLost?>>(
            { mic.hears = null } to VoiceLost.SHUT,
            { mic.hears = ShortArray(rate) } to VoiceLost.SHUT,
            { mic.hears = ShortArray(rate * 3) { 5_000 }; ear.clock = false } to VoiceLost.PLACE,
            { ear.clock = true } to null,
        )) {
            what()
            val vm = model(); runCurrent()
            vm.mic(true); vm.press(); pass(8_000)
            // the picture has its length, only the voice has no place
            val (file, end) = gear.filming!!; gear.filming = null
            end(OwnMedia(Uri.fromFile(file), false, 720, 1248, durationMs = 5_000)); pass(100)
            assertEquals(FilmUi.Step.REVIEW, vm.state.value.step)
            assertEquals(lost, vm.state.value.voiceLost)
            vm.again(); pass(100)
            assertNull("the next one begins anew", vm.state.value.voiceLost)
            vm.over()
        }
    }

    @Test fun `without the microphone nobody misses the voice`() = filming {
        val vm = model(); runCurrent()
        vm.press(); pass(8_000); vm.press(); pass(100)
        assertEquals(FilmUi.Step.REVIEW, vm.state.value.step)
        assertNull(vm.state.value.voiceLost)
    }

    @Test fun `the microphone is as it was chosen last`() = filming {
        chosen = true
        val vm = model(); runCurrent()
        assertTrue(vm.state.value.mic)
        assertEquals(0.3f, vm.state.value.level)
        vm.mic(false)
        assertFalse(chosen)
        assertFalse(model().state.value.mic)
        vm.mic(true)
        assertTrue(chosen)
        mic.allowed = false
        val shut = model(); runCurrent()
        assertFalse("wanted, but not allowed yet", shut.state.value.mic)
        assertEquals(1f, shut.state.value.level)
        assertTrue(chosen)
        shut.mic(true)
        assertFalse("refused", chosen)
    }

    private suspend fun TestScope.filmed(vm: FilmViewModel, seconds: Int = 8) { runCurrent(); vm.mic(true); vm.press(); pass(3_000L + seconds * 1_000); vm.press(); pass(100) }

    @Test fun `without headphones the song is aloud and taken out of the voice`() = filming {
        hears = Hears.SPEAKER
        mic.hears = echo(9, FilmViewModel.LEAD_MS)
        val vm = model(); filmed(vm)
        assertTrue("the microphone is as it is", mic.raw)
        assertNotNull("what was played is known", ear.keep)
        assertFalse(ear.mutedAtStart)
        val s = vm.state.value
        assertEquals(FilmUi.Step.REVIEW, s.step)
        assertNull("${s.dirty}", s.dirty)
        assertEquals("the voice is clean, it may lead the song", false, s.quieter)
        assertEquals(1f, s.voice)
        vm.send(); pass(100)
        val voice = works.orders.single().voice!!
        val a = ShortArray(rate)
        voice.read(rate * 5 / 2, a, rate / 2)   // nobody speaks there
        assertTrue("${a.maxOf { kotlin.math.abs(it.toInt()) }}", kotlin.math.sqrt(a.sumOf { it.toDouble() * it } / a.size) < 300)
    }

    @Test fun `not waited for, the voice stays as it was and can be cleaned later`() = filming {
        hears = Hears.SPEAKER
        mic.hears = echo(9, FilmViewModel.LEAD_MS)
        val vm = model(); runCurrent(); vm.mic(true); vm.press(); pass(9_000)
        var seen: OwnMedia? = null
        vm.state.onEachStep(FilmUi.Step.CLEAN) { seen = gear.shown; vm.cancel() }
        vm.press(); pass(100)
        assertEquals(FilmUi.Step.REVIEW, vm.state.value.step)
        assertNotNull("what was filmed is seen meanwhile", seen)
        assertEquals(Dirty.GIVEN_UP, vm.state.value.dirty)
        assertNull(vm.state.value.quieter)
        assertNotNull(vm.state.value.voice)
        watching?.cancel()
        vm.cleanAgain(); pass(100)
        assertNull(vm.state.value.dirty)
        assertEquals(false, vm.state.value.quieter)
    }
    private var watching: kotlinx.coroutines.Job? = null
    /** at the very moment when this step begins, on whatever thread */
    private fun kotlinx.coroutines.flow.StateFlow<FilmUi>.onEachStep(step: FilmUi.Step, what: () -> Unit) {
        watching = kotlinx.coroutines.CoroutineScope(Dispatchers.Unconfined).launch { collect { if (it.step == step) what() } }
    }

    @Test fun `not aloud, the room is quiet and the words are seen`() = filming {
        hears = Hears.SPEAKER
        val vm = model(); runCurrent(); vm.mic(true)
        assertTrue(vm.state.value.mayBeAloud && vm.state.value.aloud)
        vm.aloud(false)
        assertFalse("remembered", aloud)
        vm.press(); pass(4_500)
        assertTrue(ear.muted)
        assertNull("nothing to take out", ear.keep)
        assertFalse(mic.raw)
        assertEquals("first words", gear.sung())
        pass(3_000)
        assertEquals("second words", gear.sung())
        vm.press(); pass(100)
        assertFalse("what came of it is heard", ear.muted)
        assertEquals(false, vm.state.value.quieter)
        assertNull(vm.state.value.dirty)
        assertFalse(model().state.value.aloud)
    }

    @Test fun `the words are there a second before the song, and in the video`() = filming {
        val vm = model(); runCurrent()
        vm.press(); pass(2_100)
        assertTrue("before the first sound", ear.heardMs < 0)
        assertEquals("… first words", gear.sung())
        pass(1_000 + 3_500)
        assertEquals("second words", gear.sung())
        vm.press(); pass(100)
        vm.send(); runCurrent()
        val made = works.orders.single()
        assertTrue(made.style.scene.words)
        assertEquals("first words", made.sung.at(100).single().card.sung)
    }

    @Test fun `only for the singer, on the screen but not in the video`() = filming {
        val vm = model(); runCurrent()
        vm.words(); assertEquals(LineShow.ME, show)
        vm.press(); pass(5_000)
        assertEquals("first words", gear.sung())
        vm.press(); pass(100)
        assertNull(gear.sung())
        vm.send(); runCurrent()
        assertFalse(works.orders.single().style.scene.words)
        assertEquals(emptyList<SungLines.Seen>(), works.orders.single().sung.at(100))
        // wanted after all: nothing is filmed anew
        val filmed = gear.shown
        vm.words(); assertEquals(LineShow.IN, show); pass(700)
        assertNotNull(gear.sung())
        vm.send(); runCurrent()
        assertEquals(2, works.orders.size)
        assertTrue(works.orders.last().style.scene.words)
        assertEquals(filmed, gear.shown)
        vm.words(); assertEquals("in what is filmed there are two choices", LineShow.OUT, show)
        assertNull(gear.sung())
    }

    @Test fun `what is filmed gets the text in its place without being filmed anew`() = filming {
        val vm = model(); runCurrent()
        vm.press(); pass(6_000); vm.press(); pass(100)
        vm.send(); runCurrent()
        val filmed = gear.shown
        vm.sync(); pass(500)
        assertEquals(FilmUi.Step.SYNC, vm.state.value.step)
        assertTrue(vm.state.value.playing)
        assertTrue("from where the piece begins: ${vm.placeMs()}", vm.placeMs() in 60_000..61_000)
        vm.alongSeek(90_000); vm.alongPlay(); pass(100)
        assertFalse(vm.state.value.playing)
        lines = lines.map { it.first + 1_000 to it.second }
        vm.refresh(); vm.pageBack(); pass(300)
        assertEquals(FilmUi.Step.REVIEW, vm.state.value.step)
        assertEquals(filmed, gear.shown)
        assertEquals("heard and seen again", "… first words", gear.sung())
        vm.send(); runCurrent()
        assertEquals("the old file is not sent", 2, works.orders.size)
        assertEquals("… first words", works.orders.last().sung.at(300).single().card.let { "… " + it.next.first() })
    }

    @Test fun `without lines the button leads to them`() = filming {
        lines = emptyList(); text = RecText(text.song, text.lyrics, null)
        val vm = model(); runCurrent()
        assertFalse(vm.state.value.scene.words)
        vm.words(); pass(100)
        assertEquals("its place is not known", FilmUi.Step.SYNC, vm.state.value.step)
        lines = listOf(61_000L to "first words"); vm.pageBack(); runCurrent()
        assertEquals(FilmUi.Step.READY, vm.state.value.step)
        assertTrue(vm.state.value.scene.words)
        lines = emptyList(); text = RecText(text.song, null, null)
        val other = model(); runCurrent()
        other.words(); assertEquals("no text", FilmUi.Step.FIND, other.state.value.step)
        other.pageBack(); runCurrent()
        assertEquals(FilmUi.Step.READY, other.state.value.step)
    }

    @Test fun `without the microphone it is aloud whatever was chosen`() = filming {
        hears = Hears.SPEAKER; aloud = false
        val vm = model(); runCurrent(); vm.press(); pass(5_000)
        assertFalse(ear.muted)
        assertFalse(vm.state.value.mayBeAloud)
    }

    @Test fun `headphones pulled out, the song does not break out`() = filming {
        val vm = model(); runCurrent(); vm.mic(true); vm.press(); pass(6_000)
        assertNull("nothing to take out of the voice with headphones", ear.keep)
        assertFalse(ear.muted)
        vm.unplugged()
        assertTrue(ear.muted)
        vm.press(); pass(100)
        assertEquals("the voice goes along", false, vm.state.value.quieter)
    }

    @Test fun `bluetooth may be a loudspeaker, only what is heard tells`() = filming {
        hears = Hears.BLUETOOTH
        val vm = model(); filmed(vm, 5)
        assertFalse(mic.raw)
        assertNotNull(ear.keep)
        assertNull("headphones: no song in the voice", vm.state.value.dirty)
        assertEquals(false, vm.state.value.quieter)
    }

    @Test fun `too loud for the microphone, it is played softer`() = filming {
        hears = Hears.SPEAKER
        val vm = model(); runCurrent(); vm.mic(true); vm.press(); pass(5_000)
        mic.onEdge()
        assertEquals(1, ear.soft)
    }

    @Test fun `filmed for a second only, the song goes out of the voice or it is told`() = filming {
        hears = Hears.SPEAKER; timer = 0
        val other = java.util.Random(9)
        for ((said, dirty) in listOf(echo(3, FilmViewModel.LEAD_MS).copyOf(rate * 2) to null, ShortArray(rate * 2) { (other.nextGaussian() * 3_000).toInt().toShort() } to Dirty.BADLY)) {
            mic.hears = said
            val vm = model(); runCurrent(); vm.mic(true); vm.press(); pass(2_150); vm.press(); pass(100)
            assertEquals(FilmUi.Step.REVIEW, vm.state.value.step)
            assertTrue("${vm.state.value.lengthMs}", vm.state.value.lengthMs < 1_500)
            assertEquals(dirty, vm.state.value.dirty)
            assertEquals(if (dirty == null) false else null, vm.state.value.quieter)
            vm.over()
        }
    }

    @Test fun `long enough and no song is heard, nothing is told`() = filming {
        hears = Hears.SPEAKER
        val other = java.util.Random(9)
        mic.hears = ShortArray(rate * 9) { (other.nextGaussian() * 3_000).toInt().toShort() }
        val vm = model(); filmed(vm)
        assertNull(vm.state.value.dirty)
    }

    @Test fun `a phone that is turned up, the highs go from the first note on`() = filming {
        loud = true
        val wire = model(); runCurrent(); wire.mic(true); wire.press(); pass(2_100)
        assertEquals("headphones", 0, ear.soft)
        wire.over()
        hears = Hears.SPEAKER
        val vm = model(); runCurrent(); vm.mic(true); vm.press(); pass(2_100)
        assertTrue("in the silence before the song", ear.heardMs < 0)
        assertEquals(1, ear.soft)
    }

    @Test fun `a shout into the microphone, the song in the headphones stays as loud`() = filming {
        fun shout(what: String) { val vm = model(); runCurrent(); vm.mic(true); vm.press(); pass(5_000); mic.onEdge(); assertEquals(what, 0, ear.soft); vm.over() }
        shout("headphones")
        hears = Hears.BLUETOOTH; shout("bluetooth")
        hears = Hears.SPEAKER; aloud = false; shout("not aloud")
        aloud = true; full = true; shout("nothing is taken out of it")
    }

    @Test fun `no place for what is played, it is told that the song is in the voice`() = filming {
        hears = Hears.SPEAKER; full = true
        mic.hears = echo(9, FilmViewModel.LEAD_MS)
        val vm = model(); filmed(vm)
        assertNull(ear.keep)
        assertEquals("there is nothing to clean it with", Dirty.BADLY, vm.state.value.dirty)
        assertNull("and it must not lead the song", vm.state.value.quieter)
        assertNotNull(vm.state.value.voice)
    }

    @Test fun `how much quieter under the words, seen, heard, made and remembered`() = filming {
        mic.hears = echo(9, FilmViewModel.LEAD_BLUETOOTH_MS).also { a -> for (i in a.indices) if (i / rate.toDouble() % 3 <= 2) a[i] = (i % 5).toShort() }
        val vm = model(); filmed(vm)
        assertEquals("nothing goes down until it is asked for", null, vm.state.value.under)
        vm.quieter(true); pass(100)
        val word = (0L..8_000 step 20).minBy { vm.state.value.under!!.at(it) }
        fun part(line: VolumeLine) = line.at(word) / vm.state.value.line.at(word)
        assertEquals("as before nothing was chosen", 0.55f, part(vm.state.value.under!!), 0.01f)
        for (f in Quieter.Force.entries) {
            vm.force(f); pass(100)
            assertEquals(f, force)
            assertEquals("$f", f.under, part(vm.state.value.under!!), 0.01f)
            vm.send(); pass(100)
            assertEquals("the file is the same", vm.state.value.under, works.orders.last().line)
        }
        assertEquals(Quieter.Force.STRONG, model().state.value.force)
        vm.quieter(false); pass(100)
        assertNull(vm.state.value.under)
    }

    @Test fun `the voice is taken away without filming again`() = filming {
        val vm = model(); filmed(vm)
        assertEquals(1f, vm.state.value.voice)
        vm.voice(0f); runCurrent()
        assertEquals(0f, vm.state.value.voice)
        vm.send(); pass(100)
        assertEquals(0f, works.orders.last().voice!!.peak())
        vm.voice(1f); vm.send(); pass(100)
        assertEquals("made anew", 2, works.orders.size)
        assertTrue(works.orders.last().voice!!.peak() > 0.1f)
        vm.again(); pass(100)
        assertNull(vm.state.value.voice)
    }

    @Test fun `a call or another app, what is filmed stays`() = filming {
        val vm = model(); runCurrent()
        vm.press(); pass(7_000)
        vm.leave(); pass(100)
        assertEquals(FilmUi.Step.REVIEW, vm.state.value.step)
        assertEquals(1, left().size)
        vm.leave(); assertFalse(gear.seen); vm.back(); assertTrue(gear.seen); pass(100)
        assertTrue(ear.playing)
        vm.over()
    }

    @Test fun `the line is drawn anew and given back`() = filming {
        val vm = model(); runCurrent()
        vm.press(); pass(9_000); vm.press(); pass(100)
        vm.draw(); vm.begin(); runCurrent()
        assertTrue(vm.state.value.drawing)
        pass(FilmViewModel.LEAD_MS + 2_000L); vm.level(0.2f)
        pass(1_000); vm.level(0.6f)
        pass(10_000)
        assertFalse("over with the video", vm.state.value.drawing)
        val line = vm.state.value.line
        assertEquals("not touched yet", 1f, line.at(1_500), 0.01f)
        assertEquals(0.2f, line.at(2_500), 0.05f)
        assertEquals(0.6f, line.at(4_000), 0.01f)
        assertTrue(vm.state.value.canReturn)
        vm.giveBack(); pass(100)
        assertEquals(1f, vm.state.value.line.at(4_000), 0.01f)
        assertFalse(vm.state.value.canReturn)
        vm.over()
    }

    /** something is filmed, nine seconds long, and seen */
    private fun TestScope.ready(): FilmViewModel { timer = 0; val vm = model(); runCurrent(); vm.press(); pass(9_900); vm.press(); pass(100); told.clear(); return vm }

    @Test fun `the volume waits until it is said to begin, and is so from the first moment`() = filming {
        val vm = ready(); val plays = ear.plays
        vm.draw(); pass(5_000)
        assertEquals(FilmUi.Draw.WAIT, vm.state.value.draw)
        assertFalse("nothing is heard", ear.playing); assertEquals(plays, ear.plays)
        assertEquals("the first picture stands", 0L, gear.pulse!!.songMs())
        vm.level(0.4f); pass(3_000)
        vm.begin(); runCurrent()
        assertEquals(FilmUi.Draw.LEAD, vm.state.value.draw)
        assertEquals("felt", listOf("feel 1"), told)
        assertEquals("a second of silence", FilmViewModel.LEAD_MS, ear.lead)
        assertEquals("the picture waits too", 0L, gear.pulse!!.songMs())
        pass(400); vm.level(0.3f)
        assertEquals("heard like this from the beginning", 0.3f, ear.level(0))
        pass(600)
        assertEquals(FilmUi.Draw.GO, vm.state.value.draw)
        pass(2_000); vm.level(0.9f); pass(1_000); vm.draw(); pass(100)
        assertNull(vm.state.value.draw)
        val line = vm.state.value.line
        assertEquals("from 0 ms on", 0.3f, line.at(0), 0.001f)
        assertEquals(0.3f, line.at(1_500), 0.001f)
        assertEquals(0.9f, line.at(3_000), 0.001f)
        assertEquals("the rest is as it was", 1f, line.at(5_000), 0.001f)
    }

    @Test fun `called off, the line is as it was`() = filming {
        val vm = ready(); val line = vm.state.value.line
        for (after in listOf(0L, 500L, 4_000L)) {
            vm.draw(); vm.level(0.1f); if (after > 0) { vm.begin(); pass(after) }
            vm.undraw(); pass(100)
            assertNull(vm.state.value.draw)
            assertEquals("$after", line, vm.state.value.line)
            assertFalse(vm.state.value.canReturn)
            assertTrue("what is ready plays", ear.playing)
        }
    }

    @Test fun `anew, the try is thrown away, the slider stays where it was left`() = filming {
        val vm = ready(); val line = vm.state.value.line
        vm.draw(); vm.level(0.5f); vm.begin(); pass(3_000); vm.level(0.2f); pass(1_000)
        vm.anew(); pass(3_000)
        assertEquals(FilmUi.Draw.WAIT, vm.state.value.draw)
        assertFalse(ear.playing)
        assertEquals(line, vm.state.value.line)
        assertEquals(0.2f, vm.state.value.level)
        assertEquals(0L, vm.state.value.songMs)
        vm.begin(); pass(2_000); vm.draw(); pass(100)
        assertEquals("nothing of the first try", 0.2f, vm.state.value.line.at(500), 0.001f)
        assertTrue(vm.state.value.canReturn)
        vm.giveBack(); pass(100)
        assertEquals(line, vm.state.value.line)
    }

    @Test fun `one place is put right, before and after it nothing changes`() = filming {
        val vm = ready()
        vm.draw(); vm.level(0.8f); vm.begin(); pass(12_000)
        vm.pick(5_000); pass(1_000)
        assertFalse("silent under the finger", ear.playing)
        assertEquals("the video goes there", 5_000L, gear.pulse!!.songMs())
        assertEquals(5_000L, vm.state.value.songMs)
        vm.picked(); pass(1_000)
        assertTrue(ear.playing)
        assertTrue("on from there: ${vm.state.value.songMs}", vm.state.value.songMs in 5_900..6_000)
        vm.draw(); runCurrent()
        assertEquals("two seconds before", 3_000L, gear.pulse!!.songMs())
        assertEquals("the slider as it is there", 0.8f, vm.state.value.level)
        vm.level(0.1f); vm.begin(); pass(FilmViewModel.LEAD_MS + 1_000L)
        assertEquals("the two seconds are heard as they were", 0.8f, ear.level(1_000), 0.001f)
        assertEquals("from the place on by the slider", 0.1f, ear.level(2_010), 0.001f)
        assertTrue("${vm.state.value.songMs}", vm.state.value.songMs in 3_900..4_000)
        pass(2_000); vm.draw(); pass(100)
        val line = vm.state.value.line
        for (ms in listOf(0L, 3_500, 4_990, 6_200, 8_000)) assertEquals("$ms", 0.8f, line.at(ms), 0.001f)
        for (ms in listOf(5_000L, 5_500, 5_900)) assertEquals("$ms", 0.1f, line.at(ms), 0.001f)
        vm.draw(); assertEquals("the next time from the beginning", 0L, gear.pulse!!.songMs())
    }

    @Test fun `enough before the place is reached, nothing is changed`() = filming {
        val vm = ready(); val line = vm.state.value.line
        vm.pick(5_000); vm.picked(); vm.draw(); vm.level(0f); vm.begin(); pass(2_000); vm.draw(); pass(100)
        assertEquals(line, vm.state.value.line)
        assertFalse(vm.state.value.canReturn)
    }

    @Test fun `from the beginning, picture and sound`() = filming {
        val vm = ready(); pass(4_000)
        assertTrue(vm.state.value.songMs > 3_000)
        vm.fromStart(); pass(500)
        assertTrue("${vm.state.value.songMs}", vm.state.value.songMs in 1..500)
        assertTrue(ear.playing)
        vm.pick(6_000); vm.picked(); pass(200); vm.fromStart(); pass(200)
        assertNull("no place is chosen any more", vm.state.value.pickMs)
        vm.draw(); assertEquals(0L, gear.pulse!!.songMs())
    }

    @Test fun `a call while the volume waits or is led`() = filming {
        val vm = ready(); val line = vm.state.value.line
        vm.draw(); vm.level(0f); vm.leave(); pass(100)
        assertNull(vm.state.value.draw); assertEquals(line, vm.state.value.line); assertFalse(ear.playing)
        vm.back(); pass(100)
        vm.draw(); vm.level(0f); vm.begin(); pass(3_000); vm.leave(); pass(100)
        assertEquals("what was led is kept", 0f, vm.state.value.line.at(1_000), 0.001f)
        assertEquals(1f, vm.state.value.line.at(8_000), 0.001f)
        assertFalse(ear.playing)
    }

    @Test fun `while filming what is set before and in the silent second counts from the first moment`() = filming {
        timer = 0
        val vm = model(); runCurrent()
        vm.level(0.6f); vm.press(); pass(1_500)
        assertEquals(0.6f, ear.level(0)); pass(4_000); vm.press(); pass(100)
        assertEquals(0.6f, vm.state.value.line.at(0), 0.001f)
        vm.again(); runCurrent()
        vm.level(0.6f); vm.press(); pass(500); vm.level(0.2f)
        assertEquals(0.2f, ear.level(0)); pass(5_000); vm.press(); pass(100)
        assertEquals(0.2f, vm.state.value.line.at(0), 0.001f)
        assertEquals(0.2f, vm.state.value.line.at(3_000), 0.001f)
    }

    @Test fun `a ready file is not made twice, a changed line makes it anew`() = filming {
        val vm = model(); runCurrent()
        vm.press(); pass(9_000); vm.press(); pass(100)
        vm.toGallery(); pass(100)
        assertEquals(true, vm.state.value.saved)
        vm.send(); pass(100)
        assertEquals(1, works.orders.size)
        vm.draw(); vm.level(0f); vm.begin(); pass(13_000)
        assertNull(vm.state.value.saved)
        vm.send(); pass(100)
        assertEquals(2, works.orders.size)
        vm.over()
    }

    @Test fun `filmed again, the first one is gone`() = filming {
        val vm = model(); runCurrent()
        vm.press(); pass(9_000); vm.press(); pass(100)
        vm.again(); pass(100)
        assertEquals(FilmUi.Step.READY, vm.state.value.step)
        assertNull(gear.shown)
        assertEquals(emptyList<File>(), left())
        vm.over()
    }

    @Test fun `on its side the wide frame, but not in the middle of filming`() = filming {
        val vm = model(); runCurrent()
        vm.look(ClipLook.WIDE)
        assertEquals(ClipLook.WIDE, gear.looks.last())
        vm.press(); pass(4_000)
        vm.look(ClipLook.TALL)
        assertEquals(ClipLook.WIDE, vm.state.value.look)
        pass(3_000); vm.press(); pass(100)
        assertEquals("what is filmed stays as it was", ClipLook.WIDE, vm.state.value.look)
        vm.again(); pass(100)
        assertEquals("the next one as the phone is held now", ClipLook.TALL, vm.state.value.look)
        assertEquals(ClipLook.TALL, gear.looks.last())
        vm.over()
    }

    @Test fun `the volume in a video of the listener's own`() = filming {
        val vm = model(OwnMedia(Uri.parse("content://v"), false, 1080, 1920, durationMs = 5_000, sound = true)); pass(100)
        assertEquals(FilmUi.Step.REVIEW, vm.state.value.step)
        assertEquals(ClipSound.BOTH.level, vm.state.value.line.at(0))
        vm.draw(); vm.level(0.1f); vm.begin(); pass(13_000)
        vm.send(); pass(100)
        assertEquals(ClipSound.BOTH, works.orders.single().sound)
        assertEquals(0.1f, works.orders.single().line.at(5_000), 0.01f)
        vm.over()
    }

    @Test fun `what is on the head`() {
        assertEquals(Hears.SPEAKER, FilmViewModel.hears(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)))
        assertEquals(Hears.WIRE, FilmViewModel.hears(listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_USB_HEADSET)))
        assertEquals(Hears.BLUETOOTH, FilmViewModel.hears(listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)))
    }

    @Test fun `no room is told before anything is filmed`() = filming {
        free = 60_000_000
        val vm = model(); runCurrent()
        vm.press(); pass(5_000)
        assertEquals(FilmUi.Step.READY, vm.state.value.step)
        assertEquals(ClipProblem.SPACE, vm.state.value.problem)
        assertNull(gear.filming)
        free = 1_000_000_000
        vm.press(); pass(5_000)
        assertEquals(FilmUi.Step.FILM, vm.state.value.step)
        assertNull(vm.state.value.problem)
    }

    @Test fun `the microphone hears as long as it is filmed`() = filming {
        chosen = true
        val vm = model(); runCurrent()
        vm.press(); pass(5_000)
        assertTrue("${mic.most}", mic.most > 11_000)
    }
}
