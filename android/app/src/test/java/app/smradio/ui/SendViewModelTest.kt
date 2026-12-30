package app.smradio.ui

import android.graphics.Bitmap
import android.net.Uri
import app.smradio.clip.ClipEar
import app.smradio.clip.ClipException
import app.smradio.clip.ClipFiles
import app.smradio.clip.ClipLook
import app.smradio.clip.ClipOrder
import app.smradio.clip.ClipProblem
import app.smradio.clip.ClipRange
import app.smradio.clip.ClipSound
import app.smradio.clip.ClipWork
import app.smradio.clip.ClipWords
import app.smradio.clip.ClipWorks
import app.smradio.clip.OwnMedia
import app.smradio.clip.Pcm
import app.smradio.lyrics.SavedLine
import app.smradio.lyrics.SavedLyrics
import app.smradio.playback.rec.Recording
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/** The window "send": a piece, its sound and its video, and what is left behind (D-242, D-243). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SendViewModelTest {
    @get:Rule val folder = TemporaryFolder()
    private val main = StandardTestDispatcher()
    private val rec = Recording(id = "1", uri = "content://x/1", fileName = "a.mp3", title = "Song", artist = "Somebody", stationId = "kjlh", stationName = "KJLH", genres = emptyList(), timeMs = 0, durationSec = 180, sizeBytes = 1)

    private inner class Works : ClipWorks {
        val orders = mutableListOf<ClipOrder>()
        var problem: ClipProblem? = null
        /** what the listener does in the middle of a work */
        var meanwhile: () -> Unit = {}
        var aliveAfter: Boolean? = null
        override fun loudness(rec: Recording, columns: Int, alive: () -> Boolean, onPart: (FloatArray) -> Unit) = FloatArray(columns) { 0.5f }
        override fun piece(rec: Recording, range: ClipRange, alive: () -> Boolean) = Pcm.silence(100, range.lengthMs)
        override fun sound(rec: Recording, range: ClipRange, alive: () -> Boolean) = files.done("song.m4a").apply { writeText("x") }
        override fun voice(own: OwnMedia, ms: Long, alive: () -> Boolean): Pcm? = null
        override fun video(order: ClipOrder, alive: () -> Boolean, onPart: (Float) -> Unit): File? {
            orders += order
            problem?.let { throw ClipException(it) }
            onPart(0.5f)
            meanwhile()
            aliveAfter = alive()
            return if (alive()) files.done("song.mp4").apply { writeText("x") } else null
        }
    }

    private class Ear : ClipEar {
        var end: (() -> Unit)? = null
        override fun play(song: Pcm, voice: Pcm?, leadMs: Int, level: (Long) -> Float, onEnd: () -> Unit) { end = onEnd }
        override fun songUs(nanos: Long): Long? = null
        override fun stop() { end = null }
        override val heardMs = 5L
    }

    private val files by lazy { ClipFiles(folder.root) { 1_000_000_000 } }
    private val works = Works()
    private val ear = Ear()
    private val work = ClipWork()
    private var alive = 0
    private var own = OwnMedia(Uri.parse("content://v"), false, 1080, 1920, durationMs = 5_000, sound = true)
    private val radio = mutableListOf<String>()
    private val vm by lazy {
        SendViewModel(
            SendTools(
                works, files, ear, work, { ClipWords(it.title, it.artist, null, it.stationName, "air") }, { _, r -> "line ${r.startMs}" },
                { Bitmap.createBitmap(9, 16, Bitmap.Config.ARGB_8888) }, { own.takeIf { _ -> it.toString() == "content://v" } }, { true }, { alive++ },
            ),
            main,
        ).apply { hush = { radio += "hush" }; unhush = { radio += "unhush" } }
    }
    private val now get() = vm.state.value!!
    private fun left() = folder.root.walk().filter { it.isFile }.toList()

    @Before fun before() = Dispatchers.setMain(main)
    @After fun after() = Dispatchers.resetMain()

    @Test fun `a piece of thirty seconds from a third of the song`() = runTest(main) {
        vm.open(rec); vm.piece(); runCurrent()
        assertEquals(ClipRange(60_000, 30_000), now.range)
        assertEquals("line 60000", now.line)
        assertEquals(0.5f, now.loud[3])
        vm.length(60); vm.start(170_000); runCurrent()
        assertEquals("the end of the song is the end of the piece", ClipRange(120_000, 60_000), now.range)
        assertEquals("line 120000", now.line)
        vm.length(15); runCurrent()
        assertEquals(ClipRange(120_000, 15_000), now.range)
    }

    @Test fun `the radio is silent for the piece and is back when the window closes`() = runTest(main) {
        vm.open(rec); vm.piece(); vm.listen(); testScheduler.advanceTimeBy(500)
        assertTrue(now.playing)
        assertEquals(5L, now.heardMs)
        ear.end!!(); testScheduler.advanceTimeBy(500)
        assertFalse(now.playing)
        assertEquals(listOf("hush"), radio)
        vm.close()
        assertEquals(listOf("hush", "unhush"), radio)
        assertNull(vm.state.value)
    }

    @Test fun `moving the piece ends the listening`() = runTest(main) {
        vm.open(rec); vm.piece(); vm.listen(); testScheduler.advanceTimeBy(500)
        vm.start(10_000)
        assertFalse(now.playing)
        assertNull(ear.end)
    }

    @Test fun `a video is made while the app may be left, and is deleted if it was not sent`() = runTest(main) {
        vm.open(rec); vm.piece(); vm.video(); vm.night(true); vm.make(true); runCurrent()
        assertEquals(1, alive)
        assertEquals(SendUi.Step.DONE, now.step)
        assertTrue(works.orders.single().style.night)
        assertEquals(ClipLook.COVER, works.orders.single().style.scene.look)
        assertNull("the notification is gone", work.percent.value)
        assertEquals(1, left().size)
        vm.close()
        assertEquals(emptyList<File>(), left())
    }

    @Test fun `what was handed over is left for the other app`() = runTest(main) {
        vm.open(rec); vm.piece(); vm.make(false); runCurrent()
        vm.handedOver(); vm.close()
        assertEquals(1, left().size)
        vm.open(rec); vm.piece(); vm.make(false); runCurrent(); vm.close()
        assertEquals("the next one is not handed over", 1, left().size)
    }

    @Test fun `cancelled from the notification`() = runTest(main) {
        works.meanwhile = { assertEquals(50, work.percent.value); work.cancel() }
        vm.open(rec); vm.piece(); vm.video(); vm.make(true); runCurrent()
        assertEquals(false, works.aliveAfter)
        assertEquals(SendUi.Step.VIDEO, now.step)
        assertNull(now.problem)
        assertEquals(emptyList<File>(), left())
        works.meanwhile = {}
        vm.make(true); runCurrent()
        assertEquals("again after that", SendUi.Step.DONE, now.step)
    }

    @Test fun `closed while it is being made`() = runTest(main) {
        works.meanwhile = { vm.close() }
        vm.open(rec); vm.piece(); vm.video(); vm.make(true); runCurrent()
        assertNull(vm.state.value)
        assertEquals(emptyList<File>(), left())
    }

    @Test fun `why it did not work out`() = runTest(main) {
        works.problem = ClipProblem.SPACE
        vm.open(rec); vm.piece(); vm.video(); vm.make(true); runCurrent()
        assertEquals(SendUi.Step.VIDEO, now.step)
        assertEquals(ClipProblem.SPACE, now.problem)
        vm.night(true)
        assertNull("gone with the next choice", now.problem)
    }

    @Test fun `a video of one's own keeps its sound`() = runTest(main) {
        vm.open(rec); vm.piece(); vm.video()
        own = own.copy(sound = true); vm.own(own.uri); runCurrent()
        assertEquals(ClipSound.BOTH, now.sound)
        own = own.copy(sound = false); vm.own(own.uri); runCurrent()
        assertEquals("there is nothing to hear in it", ClipSound.SONG, now.sound)
    }

    @Test fun `the frame by the video, or as the listener wants`() = runTest(main) {
        vm.open(rec); vm.piece(); vm.video(); vm.own(own.uri); runCurrent()
        assertEquals(ClipLook.TALL, now.scene.look)
        vm.look(ClipLook.WIDE); vm.drag(0f, 0.2f); vm.sound(ClipSound.NO_SONG); runCurrent()
        assertEquals(ClipLook.WIDE, now.scene.look)
        assertTrue(now.shift.y < 0)
        assertFalse("a song that is not there has no name", now.scene.song)
        own = own.copy(width = 1920, height = 1080)
        vm.own(own.uri); runCurrent()
        assertEquals(ClipLook.WIDE, now.scene.look)
        assertEquals(0f, now.shift.y)
        vm.withoutOwn()
        assertEquals(ClipLook.COVER, now.scene.look)
        assertTrue(now.scene.song)
    }

    @Test fun `a file that is no video`() = runTest(main) {
        vm.open(rec); vm.piece(); vm.video(); vm.own(Uri.parse("content://broken")); runCurrent()
        assertEquals(ClipProblem.VIDEO, now.problem)
        assertNull(now.own)
    }

    @Test fun `back goes step by step`() = runTest(main) {
        vm.open(rec); vm.piece(); vm.video(); vm.make(true); runCurrent()
        vm.back(); assertEquals(SendUi.Step.VIDEO, now.step)
        assertEquals(emptyList<File>(), left())
        vm.back(); assertEquals(SendUi.Step.PIECE, now.step)
        vm.back(); assertNull(vm.state.value)
    }

    @Test fun `the words of a recording from the middle only when their place is known`() {
        val text = SavedLyrics("k", "Somebody", "Song", lines = listOf(SavedLine(0, "one"), SavedLine(65_000, "two"), SavedLine(130_000, "three")))
        val range = ClipRange(70_000, 30_000)
        assertEquals("two", SendViewModel.lineOf(rec, range, listOf(text), null))
        assertNull(SendViewModel.lineOf(rec.copy(partial = true), range, listOf(text), null))
        assertEquals("three", SendViewModel.lineOf(rec.copy(partial = true), range, listOf(text), 70_000))
        assertNull(SendViewModel.lineOf(rec, range, emptyList(), null))
    }

    @Test fun `old files are tidied away, a fresh one is not`() {
        val old = files.done("old.mp4").apply { writeText("x") }
        val fresh = files.done("new.mp4").apply { writeText("x") }
        old.parentFile!!.setLastModified(1_000)
        files.tidy()
        assertEquals(listOf(fresh), left())
        assertFalse(files.room(990_000_000))
    }
}
