package app.smradio.ui

import app.smradio.clip.LineShow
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
import app.smradio.clip.ClipTheme
import app.smradio.clip.ClipWork
import app.smradio.clip.ClipWords
import app.smradio.clip.ClipWorks
import app.smradio.clip.OwnMedia
import app.smradio.clip.Pcm
import app.smradio.lyrics.LrcLine
import app.smradio.lyrics.Lyrics
import app.smradio.lyrics.SavedLine
import app.smradio.lyrics.RecOffsets
import app.smradio.lyrics.SavedLyrics
import app.smradio.lyrics.Song
import androidx.lifecycle.SavedStateHandle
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
        override fun piece(rec: Recording, range: ClipRange, alive: () -> Boolean) = Pcm.silence(100, range.lengthMs).also { heard += range }
        val heard = mutableListOf<ClipRange>()
        var forgotten = 0
        override fun forget() { forgotten++ }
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
        override var muted = false
        var end: (() -> Unit)? = null
        var plays = 0
        override var taken = false
        override fun play(song: Pcm, voice: Pcm?, leadMs: Int, level: (Long) -> Float, keep: java.nio.ShortBuffer?, onEnd: () -> Unit) { end = onEnd; plays++ }
        override fun songUs(nanos: Long): Long? = null
        override fun stop() { end = null }
        override val heardMs = 5L
    }

    private val files by lazy { ClipFiles(folder.root) { 1_000_000_000 } }
    private val works = Works()
    private val ear = Ear()
    private val work = ClipWork()
    private var alive = 0
    private var lines = listOf(59_000L to "one", 70_000L to "two", 119_000L to "three")
    private var own = OwnMedia(Uri.parse("content://v"), false, 1080, 1920, durationMs = 5_000, sound = true)
    private val radio = mutableListOf<String>()
    private val song = Song("Somebody", "Song")
    private var text = RecText(song, Lyrics(listOf(LrcLine(0, "one")), null, false), null)
    private var show = LineShow.IN
    private var look = ClipTheme.SUNSET
    private val saved = SavedStateHandle()
    private val held = mutableListOf<String>()
    private val vm by lazy { model() }
    private fun model() =
        SendViewModel(
            SendTools(
                works, files, ear, work, { ClipWords(it.title, it.artist, null, it.stationName, "air") }, { lines },
                { Bitmap.createBitmap(9, 16, Bitmap.Config.ARGB_8888) }, { own.takeIf { _ -> it.toString() == "content://v" } }, { true }, { alive++ },
                text = { text }, find = { id -> rec.takeIf { it.id == id } }, hold = { uri, on -> held += "$uri $on" }, show = { show }, keepShow = { show = it }, theme = { look }, keepTheme = { look = it }, hand = { _, _ -> null },
            ),
            main, saved,
        ).apply { hush = { radio += "hush" }; unhush = { radio += "unhush" } }
    private val now get() = vm.state.value!!
    private fun left() = folder.root.walk().filter { it.isFile }.toList()

    /** a piece plays around until the window is closed: it is closed whatever happens, or the test would never be over */
    private fun sending(what: suspend TestScope.() -> Unit) = runTest(main) { try { what() } finally { vm.close() } }

    @Before fun before() = Dispatchers.setMain(main)
    @After fun after() = Dispatchers.resetMain()

    @Test fun `a piece of thirty seconds from a third of the song`() = sending {
        vm.open(rec); vm.piece(); runCurrent()
        assertEquals(ClipRange(60_000, 30_000), now.range)
        assertEquals("one", now.line)
        assertEquals(0.5f, now.loud[3])
        vm.length(60_000); vm.start(170_000); runCurrent()
        assertEquals("the end of the song is the end of the piece", ClipRange(120_000, 60_000), now.range)
        assertEquals("three", now.line)
        vm.length(15_000); runCurrent()
        assertEquals(ClipRange(120_000, 15_000), now.range)
        vm.close()
    }

    @Test fun `the radio is silent for the piece and is back when the window closes`() = sending {
        vm.open(rec); vm.piece(); vm.listen(); testScheduler.advanceTimeBy(500)
        assertTrue(now.playing)
        assertEquals(5L, now.heardMs)
        ear.end!!(); testScheduler.advanceTimeBy(500)
        assertTrue("around and around", now.playing)
        assertEquals(2, ear.plays)
        ear.taken = true; ear.end!!(); testScheduler.advanceTimeBy(500)
        assertFalse("another app has the sound now", now.playing)
        assertEquals(2, ear.plays)
        assertEquals(listOf("hush"), radio)
        vm.close()
        assertEquals(listOf("hush", "unhush"), radio)
        assertNull(vm.state.value)
    }

    @Test fun `moving the piece ends the listening`() = sending {
        vm.open(rec); vm.piece(); vm.listen(); testScheduler.advanceTimeBy(500)
        vm.start(10_000)
        assertFalse(now.playing)
        assertNull("silent at once", ear.end)
        vm.close()
    }

    @Test fun `ten quick moves are heard once, from the last place`() = sending {
        vm.open(rec); vm.piece(); testScheduler.advanceTimeBy(5_000)
        assertEquals("nothing by itself", 0, ear.plays)
        repeat(10) { vm.start(10_000L + it * 1_000); testScheduler.advanceTimeBy(100) }
        assertEquals(0, ear.plays)
        testScheduler.advanceTimeBy(350)
        assertEquals(1, ear.plays)
        assertEquals(ClipRange(19_000, 30_000), works.heard.last())
        assertTrue(now.playing)
        vm.start(19_000); testScheduler.advanceTimeBy(100)
        assertTrue("it has not moved", now.playing)
        vm.length(15_000); testScheduler.advanceTimeBy(500)
        assertEquals(ClipRange(19_000, 15_000), works.heard.last())
        vm.listen()
        assertFalse(now.playing)
        testScheduler.advanceTimeBy(2_000)
        assertEquals("stopped it stays silent", 2, ear.plays)
        vm.nudge(1_000); vm.close(); testScheduler.advanceTimeBy(2_000)
        assertEquals("closed before the finger rested", 2, ear.plays)
        assertEquals("the memory is free", 1, works.forgotten)
    }

    @Test fun `by a second, and from line to line`() = sending {
        vm.open(rec); vm.piece(); runCurrent()
        vm.nudge(1_000); assertEquals(61_000, now.range.startMs)
        vm.nudge(-1_000); assertEquals(60_000, now.range.startMs)
        vm.toLine(true); assertEquals(69_800, now.range.startMs)
        assertEquals("two", now.line)
        vm.toLine(false); assertEquals(58_800, now.range.startMs)
        vm.toLine(false); assertEquals("there is no line before", 58_800, now.range.startMs)
        testScheduler.advanceTimeBy(500)
        assertEquals(58_800, works.heard.last().startMs)
        assertEquals(1, ear.plays)
        vm.close()
    }

    @Test fun `a video is made while the app may be left, and is deleted if it was not sent`() = sending {
        vm.open(rec); vm.piece(); vm.video(); vm.theme(ClipTheme.DISCO); vm.make(true); runCurrent()
        assertEquals(1, alive)
        assertEquals(SendUi.Step.DONE, now.step)
        assertTrue(works.orders.single().style.scene.theme == ClipTheme.DISCO)
        assertEquals(ClipLook.COVER, works.orders.single().style.scene.look)
        assertNull("the notification is gone", work.percent.value)
        assertEquals(1, left().size)
        vm.close()
        assertEquals(emptyList<File>(), left())
    }

    @Test fun `what was handed over is left for the other app`() = sending {
        vm.open(rec); vm.piece(); vm.make(false); runCurrent()
        vm.handedOver(); vm.close()
        assertEquals(1, left().size)
        vm.open(rec); vm.piece(); vm.make(false); runCurrent(); vm.close()
        assertEquals("the next one is not handed over", 1, left().size)
    }

    @Test fun `cancelled from the notification`() = sending {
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

    @Test fun `closed while it is being made`() = sending {
        works.meanwhile = { vm.close() }
        vm.open(rec); vm.piece(); vm.video(); vm.make(true); runCurrent()
        assertNull(vm.state.value)
        assertEquals(emptyList<File>(), left())
    }

    @Test fun `why it did not work out`() = sending {
        works.problem = ClipProblem.SPACE
        vm.open(rec); vm.piece(); vm.video(); vm.make(true); runCurrent()
        assertEquals(SendUi.Step.VIDEO, now.step)
        assertEquals(ClipProblem.SPACE, now.problem)
        vm.theme(ClipTheme.DISCO)
        assertNull("gone with the next choice", now.problem)
    }

    @Test fun `a video of one's own keeps its sound`() = sending {
        vm.open(rec); vm.piece(); vm.video()
        own = own.copy(sound = true); vm.own(own.uri); runCurrent()
        assertEquals(ClipSound.BOTH, now.sound)
        own = own.copy(sound = false); vm.own(own.uri); runCurrent()
        assertEquals("there is nothing to hear in it", ClipSound.SONG, now.sound)
    }

    @Test fun `the frame by the video, or as the listener wants`() = sending {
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

    @Test fun `a file that is no video`() = sending {
        vm.open(rec); vm.piece(); vm.video(); vm.own(Uri.parse("content://broken")); runCurrent()
        assertEquals(ClipProblem.VIDEO, now.problem)
        assertNull(now.own)
    }

    @Test fun `back goes step by step`() = sending {
        vm.open(rec); vm.piece(); vm.video(); vm.make(true); runCurrent()
        vm.back(); assertEquals(SendUi.Step.VIDEO, now.step)
        assertEquals(emptyList<File>(), left())
        vm.back(); assertEquals(SendUi.Step.CHOICE, now.step)
        vm.back(); assertNull(vm.state.value)
    }

    @Test fun `back leads to where one came from`() = sending {
        vm.open(rec)
        vm.piece(); runCurrent(); vm.back(); assertEquals(SendUi.Step.CHOICE, now.step)
        vm.piece(); vm.make(false); runCurrent(); assertEquals(SendUi.Step.DONE, now.step)
        vm.back(); assertEquals(SendUi.Step.PIECE, now.step)
        vm.back(); vm.video(); runCurrent()
        assertTrue("the words are looked for on this way too", now.words != null)
        vm.theme(ClipTheme.DISCO); vm.own(own.uri); runCurrent()
        vm.pieceOfVideo(); vm.start(20_000); runCurrent()
        vm.back(); assertEquals(SendUi.Step.VIDEO, now.step)
        assertEquals(20_000, now.range.startMs)
        assertTrue(now.theme == ClipTheme.DISCO && now.own != null)
        // from the page of the text back into the piece, and from there to the video all the same
        vm.pieceOfVideo(); vm.sync(); runCurrent(); vm.back(); runCurrent(); assertEquals(SendUi.Step.PIECE, now.step)
        vm.back(); assertEquals(SendUi.Step.VIDEO, now.step)
        vm.back(); assertEquals(SendUi.Step.CHOICE, now.step)
        vm.piece(); assertFalse(now.forVideo)
    }

    @Test fun `a sound is offered to the other apps once`() = sending {
        vm.open(rec); vm.piece(); vm.make(false); runCurrent()
        assertTrue(vm.offers)
        vm.hand(org.robolectric.RuntimeEnvironment.getApplication()); assertFalse(vm.offers)
        vm.back(); vm.back(); vm.video(); vm.make(true); runCurrent()
        assertFalse("a video is looked at first", vm.offers)
    }

    @Test fun `the words of a recording from the middle only when their place is known`() {
        val text = SavedLyrics("k", "Somebody", "Song", lines = listOf(SavedLine(0, "one"), SavedLine(65_000, "two"), SavedLine(130_000, "three")))
        assertEquals(listOf(0L to "one", 65_000L to "two", 130_000L to "three"), SendViewModel.linesOf(rec, listOf(text), null))
        assertEquals(emptyList<Pair<Long, String>>(), SendViewModel.linesOf(rec.copy(partial = true), listOf(text), null))
        assertEquals(60_000L to "three", SendViewModel.linesOf(rec.copy(partial = true), listOf(text), 70_000).last())
        assertEquals(emptyList<Pair<Long, String>>(), SendViewModel.linesOf(rec, emptyList(), null))
    }

    @Test fun `a recording from the middle has no lines yet, but its text may be put right`() = sending {
        lines = emptyList()
        vm.open(rec.copy(partial = true)); vm.piece(); runCurrent()
        assertEquals(emptyList<Pair<Long, String>>(), now.lines)
        assertTrue(now.words!!.timed)
        assertNull(now.words!!.offsetMs)
        val texts = listOf(SavedLyrics("k", "Somebody", "Song", lines = listOf(SavedLine(0, "one"))))
        assertTrue(SendViewModel.textOf(rec.copy(partial = true), texts, null).timed)
        assertEquals(700L, SendViewModel.textOf(rec, texts, 700).offsetMs)
        val plain = SendViewModel.textOf(rec, listOf(texts[0].copy(lines = emptyList(), plain = "one")), null)
        assertFalse(plain.timed); assertNotNull(plain.lyrics)
        assertNull(SendViewModel.textOf(rec, emptyList(), null).lyrics)
        assertNull("a name without an artist has no text", SendViewModel.textOf(rec.copy(artist = null, title = "x"), texts, null).song)
    }

    @Test fun `two recordings of one song, each has its own place in the text`() {
        val store = object : RecOffsets {
            val kept = HashMap<String, Long>()
            override fun all() = kept.toMap()
            override fun save(recordingId: String, offsetMs: Long) { kept[recordingId] = offsetMs }
            override fun remove(recordingIds: Set<String>) { kept -= recordingIds }
        }
        val texts = listOf(SavedLyrics("k", "Somebody", "Song", lines = listOf(SavedLine(20_000, "one"))))
        ListenViewModel(store).apply { set("1", 1_000); set("2", 20_000) }
        assertEquals(19_000L, SendViewModel.linesOf(rec, texts, store.all()["1"]).single().first)
        assertEquals(0L, SendViewModel.linesOf(rec.copy(id = "2"), texts, store.all()["2"]).single().first)
    }

    @Test fun `the text is put right along this very recording, the window waits as it was`() = sending {
        vm.open(rec); vm.piece(); runCurrent(); vm.edge(false, 77_000); vm.theme(ClipTheme.DISCO); vm.own(own.uri); runCurrent()
        val before = now
        vm.sync(); testScheduler.advanceTimeBy(500)
        assertEquals(SendUi.Step.SYNC, now.step)
        assertEquals("heard at once from where the piece begins, to the end of the song", ClipRange(60_000, 120_000), works.heard.last())
        assertTrue(now.playing)
        assertEquals("hush", radio.last())
        assertEquals(60_005L, vm.placeMs())
        vm.syncPlay()
        assertFalse(now.playing); assertNull(ear.end)
        vm.seek(100_000); testScheduler.advanceTimeBy(1_000)
        assertFalse("a pause stays a pause", now.playing)
        assertEquals(100_000L, vm.placeMs())
        vm.syncPlay(); testScheduler.advanceTimeBy(500)
        assertEquals(100_000L, works.heard.last().startMs)
        vm.seek(30_000); vm.seek(20_000); testScheduler.advanceTimeBy(1_000)
        assertEquals(listOf(100_000L, 20_000L), works.heard.takeLast(2).map { it.startMs })
        ear.end!!(); testScheduler.advanceTimeBy(500)
        assertFalse("over", now.playing)
        assertEquals(180_000L, vm.placeMs())
        // moved while it was heard
        lines = listOf(58_000L to "one", 69_000L to "two"); text = RecText(song, text.lyrics, 1_000)
        vm.back(); runCurrent()
        assertEquals(SendUi.Step.PIECE, now.step)
        assertEquals("by the new place at once", lines, now.lines)
        assertEquals(1_000L, now.words!!.offsetMs)
        assertEquals(listOf(before.range, before.free, before.theme, before.own, before.scene.look), listOf(now.range, now.free, now.theme, now.own, now.scene.look))
        assertFalse(now.playing)
        assertFalse("the radio waits until the window is closed", "unhush" in radio)
    }

    @Test fun `the phone has thrown the app away, the window is there again`() = sending {
        vm.open(rec); vm.piece(); runCurrent(); vm.own(own.uri); runCurrent(); vm.edge(true, 40_000); vm.look(ClipLook.WIDE); vm.theme(ClipTheme.DISCO); vm.drag(0.2f, 0f); vm.sound(ClipSound.SONG); runCurrent()
        val before = now
        vm.sync(); runCurrent()
        val again = model(); runCurrent()
        val back = again.state.value!!
        assertEquals("where it was, but silent", SendUi.Step.SYNC, back.step)
        assertFalse(back.playing)
        assertEquals(before.range.startMs, again.placeMs())
        again.back(); testScheduler.advanceTimeBy(500)
        val s = again.state.value!!
        assertEquals(listOf(before.range, true, ClipTheme.DISCO, own, ClipLook.WIDE, before.shift, ClipSound.SONG), listOf(s.range, s.free, s.theme, s.own, s.look, s.shift, s.sound))
        assertEquals(before.lines, s.lines)
        again.close(); vm.close(); runCurrent()
        assertNull("closed it does not come back", model().also { runCurrent() }.state.value)
        assertTrue("content://v true" in held && "content://v false" in held)
    }

    @Test fun `words in the video, yes or no`() = sending {
        vm.open(rec); vm.piece(); vm.video(); runCurrent()
        assertTrue(now.scene.words)
        assertEquals("one", vm.order(now).sung.at(0).single().card.sung)
        vm.show(); assertEquals(LineShow.OUT, show)
        assertFalse(now.scene.words)
        assertFalse(vm.order(now).sung.any)
        vm.show(); assertEquals(LineShow.IN, show)
        vm.own(own.uri); runCurrent(); assertTrue(now.scene.words)
        vm.sound(ClipSound.NO_SONG); assertFalse("without the song there is nothing to sing", now.scene.words)
        vm.sound(ClipSound.SONG)
        lines = listOf(0L to "one", 10_000L to ""); vm.refresh(); runCurrent()
        assertFalse("nothing is sung here, the picture is as it was", now.scene.words)
        assertEquals("an empty line is nobody's beginning", listOf(0L to "one"), now.lines)
    }

    @Test fun `without lines the button of the words leads to them, and back to the video`() = sending {
        lines = emptyList()
        vm.open(rec); vm.piece(); vm.video(); runCurrent()
        vm.show(); runCurrent()
        assertEquals(SendUi.Step.SYNC, now.step)
        lines = listOf(61_000L to "one"); vm.back(); runCurrent()
        assertEquals(SendUi.Step.VIDEO, now.step)
        assertTrue(now.scene.words)
        lines = emptyList(); text = RecText(song, null, null); vm.refresh(); runCurrent()
        vm.show(); assertEquals(SendUi.Step.FIND, now.step)
        vm.back(); assertEquals(SendUi.Step.VIDEO, now.step)
    }

    @Test fun `a ready video with the text put right is made anew, one that was only listened to is kept`() = sending {
        vm.open(rec); vm.piece(); vm.video(); runCurrent(); vm.make(true); runCurrent()
        val file = now.file
        vm.sync(); testScheduler.advanceTimeBy(500); vm.back(); runCurrent()
        assertEquals(SendUi.Step.DONE, now.step)
        assertEquals(file, now.file)
        vm.sync(); testScheduler.advanceTimeBy(500)
        lines = lines.map { it.first + 500 to it.second }; vm.refresh(); vm.back(); runCurrent()
        assertEquals(SendUi.Step.VIDEO, now.step)
        assertNull(now.file)
        assertEquals("the old one is gone", emptyList<File>(), left())
    }

    @Test fun `the look is remembered, and one kept before there were looks is read`() = sending {
        vm.open(rec); vm.piece(); vm.video(); runCurrent()
        assertEquals(ClipTheme.SUNSET, now.theme)
        vm.theme(ClipTheme.SNOW); assertEquals(ClipTheme.SNOW, look)
        vm.close(); vm.open(rec); assertEquals(ClipTheme.SNOW, now.theme)
        vm.close(); runCurrent()
        saved["send"] = """{"rec":"1","step":"VIDEO","startMs":60000,"lengthMs":30000,"free":false,"night":true,"own":null,"look":null,"x":0.5,"y":0.5,"sound":"SONG","ownSound":true}"""
        val again = model(); runCurrent()
        assertEquals(ClipTheme.NIGHT, again.state.value!!.theme)
        again.close()
    }

    @Test fun `no text, it is looked for and the way back is the same`() = sending {
        text = RecText(song, null, null)
        vm.open(rec); vm.piece(); runCurrent()
        vm.findText(); assertEquals(SendUi.Step.FIND, now.step)
        text = RecText(song, Lyrics(listOf(LrcLine(0, "one")), null, false), null)
        vm.back(); runCurrent()
        assertEquals(SendUi.Step.PIECE, now.step)
        assertTrue(now.words!!.timed)
    }

    @Test fun `old files are tidied away, a fresh one is not`() {
        val old = files.done("old.mp4").apply { writeText("x") }
        val fresh = files.done("new.mp4").apply { writeText("x") }
        old.parentFile!!.setLastModified(1_000)
        files.tidy()
        assertEquals(listOf(fresh), left())
        assertFalse(files.room(990_000_000))
    }

    @Test fun `the end moved, its last six seconds are heard once, then it is silent`() = sending {
        vm.open(rec); vm.piece(); runCurrent()
        vm.edge(first = false, 166_000); testScheduler.advanceTimeBy(500)
        assertEquals(ClipRange(60_000, 106_000), now.range)
        assertEquals(ClipRange(160_000, 6_000), works.heard.last())
        assertEquals("the mark stands where it is heard", 100_005L, now.heardMs)
        ear.end!!(); testScheduler.advanceTimeBy(5_000)
        assertFalse("neither around nor from the beginning", now.playing)
        assertEquals(1, ear.plays)
        vm.edge(first = false, 120_000); testScheduler.advanceTimeBy(500)
        assertEquals("moved again, the new end", ClipRange(114_000, 6_000), works.heard.last())
        vm.listen(); vm.listen(); testScheduler.advanceTimeBy(500)
        assertEquals("the button plays all of it", ClipRange(60_000, 60_000), works.heard.last())
        vm.edge(first = false, 65_500); testScheduler.advanceTimeBy(500)
        assertEquals("a piece shorter than that is heard whole", ClipRange(60_000, 5_500), works.heard.last())
        ear.end!!(); testScheduler.advanceTimeBy(5_000)
        assertFalse(now.playing)
    }

    @Test fun `the beginning or the middle moved, it is heard from the beginning, around`() = sending {
        vm.open(rec); vm.piece(); runCurrent()
        vm.edge(first = true, 50_000); testScheduler.advanceTimeBy(500)
        assertEquals(ClipRange(50_000, 40_000), works.heard.last())
        vm.start(160_000); testScheduler.advanceTimeBy(500)
        assertEquals("moved it stays as long", ClipRange(140_000, 40_000), works.heard.last())
        ear.end!!(); testScheduler.advanceTimeBy(500)
        assertTrue(now.playing)
    }

    @Test fun `a length of a button is heard around, an edge makes the length free until a button is pressed`() = sending {
        vm.open(rec); vm.piece(); runCurrent()
        fun around(what: String, press: () -> Unit) {
            press(); testScheduler.advanceTimeBy(500)
            assertFalse(what, now.free)
            assertEquals(what, now.range, works.heard.last())
            ear.end!!(); testScheduler.advanceTimeBy(500)
            assertTrue(what, now.playing)
        }
        around("sixty") { vm.length(60_000) }
        around("all") { vm.whole() }
        vm.length(30_000); vm.start(60_000)
        vm.edge(first = false, 95_000); vm.edge(first = false, 90_000); testScheduler.advanceTimeBy(500)
        assertEquals(30_000, now.range.lengthMs)
        assertTrue("thirty by chance is not the button", now.free)
        assertEquals(ClipRange(84_000, 6_000), works.heard.last())
        around("the same length by the button") { vm.length(30_000) }
        assertEquals("from the same beginning", ClipRange(60_000, 30_000), now.range)
        vm.edge(first = true, 50_000); vm.start(70_000)
        assertTrue("moved whole it is still free", now.free)
        own = own.copy(durationMs = 50_000); vm.own(own.uri); runCurrent()
        around("the video") { vm.byVideo() }
    }

    @Test fun `all of it, but not hours`() = sending {
        vm.open(rec); vm.piece(); vm.whole()
        assertEquals(ClipRange(0, 180_000), now.range)
        assertTrue(now.whole); assertFalse(now.most)
        vm.open(rec.copy(durationSec = 7_200)); vm.whole()
        assertEquals(ClipRange(0, 600_000), now.range)
        assertTrue("it is told why", now.most)
        vm.edge(first = false, 900_000)
        assertEquals("the edge just stops", ClipRange(0, 600_000), now.range)
    }

    @Test fun `as long as the video, or as the song allows`() = sending {
        vm.open(rec); vm.piece(); vm.video(); own = own.copy(durationMs = 150_000); vm.own(own.uri); runCurrent()
        vm.byVideo(); testScheduler.advanceTimeBy(1_000)
        assertEquals("moved earlier", ClipRange(30_000, 150_000), now.range)
        assertEquals("here nothing plays by itself", 0, ear.plays)
        assertFalse(now.cut)
        own = own.copy(durationMs = 240_000); vm.own(own.uri); runCurrent()
        vm.byVideo()
        assertEquals(ClipRange(0, 180_000), now.range)
        assertTrue("told that the end of the video is missing", now.cut)
        vm.sound(ClipSound.NO_SONG); vm.make(true); runCurrent()
        assertEquals("without the song the video goes to its end", 240_000L, works.orders.single().range.lengthMs)
        assertFalse(now.cut)
        vm.withoutOwn()
        assertNull(now.byVideo)
    }

    /** the window of the video with a video of [sec] seconds in it */
    private fun TestScope.with(sec: Int, photo: Boolean = false) { own = own.copy(photo = photo, durationMs = sec * 1_000L); vm.own(own.uri); runCurrent() }

    @Test fun `the piece is not longer than one's own video, without it it is as it was`() = sending {
        vm.open(rec); vm.piece(); vm.video(); with(20)
        assertEquals("the beginning stays", ClipRange(60_000, 20_000), now.range)
        assertTrue(now.short)
        vm.make(true); runCurrent()
        assertEquals("the video that is made", 20_000L, works.orders.single().range.lengthMs)
        vm.back(); vm.withoutOwn()
        assertEquals(ClipRange(60_000, 30_000), now.range)
        assertFalse(now.short)
        with(20); with(45)
        assertEquals("another one, counted from what it was before", ClipRange(60_000, 30_000), now.range)
        with(20); with(0, photo = true)
        assertEquals("a photo has no length", ClipRange(60_000, 30_000), now.range)
        assertFalse(now.short)
        vm.length(60_000)
        assertEquals(60_000, now.range.lengthMs)
    }

    @Test fun `every way to change the piece stops at the length of the video`() = sending {
        vm.open(rec); vm.piece(); vm.length(15_000); vm.start(170_000); vm.video(); with(20)
        assertEquals("shorter than the video it stays", ClipRange(165_000, 15_000), now.range)
        vm.length(30_000)
        assertEquals("at the end of the song it begins earlier", ClipRange(160_000, 20_000), now.range)
        vm.start(60_000); vm.length(60_000)
        assertEquals(ClipRange(60_000, 20_000), now.range)
        vm.whole()
        assertEquals("from where it was", ClipRange(60_000, 20_000), now.range)
        vm.edge(false, 100_000); assertEquals(ClipRange(60_000, 20_000), now.range)
        vm.edge(true, 50_000); assertEquals("the end stays", ClipRange(60_000, 20_000), now.range)
        vm.edge(false, 72_000); assertEquals(ClipRange(60_000, 12_000), now.range)
        vm.nudge(1_000); vm.toLine(true)
        assertEquals(12_000, now.range.lengthMs)
        vm.length(20_000)
        assertEquals(20_000, vm.film(false)!!.range.lengthMs)
    }

    @Test fun `a video of three seconds, and one longer than the song`() = sending {
        vm.open(rec); vm.piece(); vm.video(); with(3)
        assertEquals("the five seconds do not count", ClipRange(60_000, 3_000), now.range)
        vm.edge(false, 62_000)
        assertEquals(ClipRange(60_000, 3_000), now.range)
        with(400)
        assertEquals(ClipRange(60_000, 30_000), now.range)
        assertFalse(now.short)
        vm.whole()
        assertEquals(ClipRange(0, 180_000), now.range)
        assertTrue(now.whole)
        vm.withoutOwn()
        assertEquals("the thirty of before", ClipRange(0, 30_000), now.range)
    }

    @Test fun `thrown away and back, the length before the video is still known`() = sending {
        vm.open(rec); vm.piece(); runCurrent(); vm.video(); with(20)
        val again = model(); runCurrent()
        assertEquals(ClipRange(60_000, 20_000), again.state.value!!.range)
        again.withoutOwn()
        assertEquals(ClipRange(60_000, 30_000), again.state.value!!.range)
        again.close()
        // the video is gone meanwhile, or another one lies there now
        vm.close(); vm.open(rec); vm.piece(); runCurrent(); vm.video(); with(20)
        own = own.copy(durationMs = 10_000)
        val third = model(); runCurrent()
        assertEquals(ClipRange(60_000, 10_000), third.state.value!!.range)
        third.close()
    }

    @Test fun `how long it takes, by what was measured`() = sending {
        vm.open(rec); vm.whole()
        assertEquals(40, vm.workSec(now))
        assertEquals(listOf(4, 10, 40, 50), listOf(4, 10, 40, 41).map(::aboutSec))
    }
}
