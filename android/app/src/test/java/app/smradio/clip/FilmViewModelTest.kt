package app.smradio.clip

import android.media.AudioDeviceInfo
import android.net.Uri
import app.smradio.playback.rec.Recording
import kotlinx.coroutines.Dispatchers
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
        var begun = 0L
        var length = 0L
        var lead = 0
        var playing = false
        var clock = true
        var plays = 0
        var end: () -> Unit = {}
        var level: (Long) -> Float = { 1f }
        override fun play(song: Pcm, voice: Pcm?, leadMs: Int, level: (Long) -> Float, keep: java.nio.ShortBuffer?, onEnd: () -> Unit) {
            begun = main.scheduler.currentTime; length = song.ms; lead = leadMs; playing = true; end = onEnd; this.level = level; plays++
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
        override fun start(mostMs: Long, raw: Boolean) { on = true; most = mostMs; since = main.scheduler.currentTime * 1_000_000 }
        override fun stop(): Said? = if (!on) null else { on = false; hears?.let { Said(ShortBuffer.wrap(it), since, since + it.size * 1_000_000_000L / rate) } }
    }

    private inner class Gear : FilmGear {
        val looks = mutableListOf<ClipLook>()
        var shown: OwnMedia? = null
        var filming: Pair<File, (OwnMedia?) -> Unit>? = null
        var released = false
        override fun style(style: ClipStyle, words: ClipWords) { looks += style.scene.look }
        override fun pulse(pulse: FilmPulse?) = Unit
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

    private fun model(own: OwnMedia? = null) = FilmViewModel(
        FilmAsk(rec, ClipRange(60_000, 10_000), night = false, ClipWords("Song", null, null, "KJLH", "air"), recording = false, own = own),
        FilmTools(works, files, ear, mic, gear, ClipWork(), { hears }, { true }, {}, wantsMic = { chosen }, keepMic = { chosen = it }, timer = { timer }, keepTimer = { timer = it }, click = { told += "click" + if (mic.on) " into the microphone" else "" }), main,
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

    @Test fun `quieter under the words only with headphones`() = filming {
        for ((h, offered) in listOf(Hears.WIRE to true, Hears.BLUETOOTH to true, Hears.SPEAKER to false)) {
            hears = h
            val vm = model(); runCurrent()
            vm.mic(true); vm.press(); pass(6_000); vm.press(); pass(100)
            assertEquals("$h", if (offered) false else null, vm.state.value.quieter)
            vm.over()
        }
    }

    @Test fun `a call or another app, what is filmed stays`() = filming {
        val vm = model(); runCurrent()
        vm.press(); pass(7_000)
        vm.leave(); pass(100)
        assertEquals(FilmUi.Step.REVIEW, vm.state.value.step)
        assertEquals(1, left().size)
        vm.leave(); vm.back(); pass(100)
        assertTrue(ear.playing)
        vm.over()
    }

    @Test fun `the line is drawn anew and given back`() = filming {
        val vm = model(); runCurrent()
        vm.press(); pass(9_000); vm.press(); pass(100)
        vm.draw(); runCurrent()
        assertTrue(vm.state.value.drawing)
        pass(2_000); vm.level(0.2f)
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

    @Test fun `a ready file is not made twice, a changed line makes it anew`() = filming {
        val vm = model(); runCurrent()
        vm.press(); pass(9_000); vm.press(); pass(100)
        vm.toGallery(); pass(100)
        assertEquals(true, vm.state.value.saved)
        vm.send(); pass(100)
        assertEquals(1, works.orders.size)
        vm.draw(); pass(500); vm.level(0f); pass(12_000)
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
        vm.draw(); pass(500); vm.level(0.1f); pass(12_000)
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
