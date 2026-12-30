package app.smradio.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import app.smradio.R
import app.smradio.clip.ClipEar
import app.smradio.clip.ClipException
import app.smradio.clip.ClipFiles
import app.smradio.clip.ClipGrip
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
import app.smradio.playback.rec.Recording
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs

/** What the window "send" shows and what its buttons and its bar do (D-242, D-248, D-250). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w400dp-h1200dp-mdpi")
class SendWindowTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val rec = Recording(id = "1", uri = "content://x/1", fileName = "a.m4a", title = "Song", artist = "Somebody", timeMs = 0, durationSec = 300, sizeBytes = 1)
    private val files by lazy { ClipFiles(folder.root) { 1_000_000_000 } }
    private var problem: ClipProblem? = null

    private inner class Works : ClipWorks {
        override fun loudness(rec: Recording, columns: Int, alive: () -> Boolean, onPart: (FloatArray) -> Unit) = FloatArray(columns) { 0.5f }
        override fun piece(rec: Recording, range: ClipRange, alive: () -> Boolean) = Pcm.silence(100, range.lengthMs)
        override fun sound(rec: Recording, range: ClipRange, alive: () -> Boolean) = files.done("song.m4a").apply { writeText("x") }
        override fun voice(own: OwnMedia, ms: Long, alive: () -> Boolean): Pcm? = null
        override fun video(order: ClipOrder, alive: () -> Boolean, onPart: (Float) -> Unit): File { problem?.let { throw ClipException(it) }; return files.done("song.mp4").apply { writeText("x") } }
    }
    private object Ear : ClipEar {
        override var muted = false
        override fun play(song: Pcm, voice: Pcm?, leadMs: Int, level: (Long) -> Float, keep: java.nio.ShortBuffer?, onEnd: () -> Unit) = Unit
        override val heardMs = 5L
        override fun songUs(nanos: Long): Long? = null
        override fun stop() = Unit
    }
    private val own = OwnMedia(Uri.parse("content://v"), false, 1080, 1920, durationMs = 400_000, sound = true)
    private val vm by lazy {
        SendViewModel(
            SendTools(
                Works(), files, Ear, ClipWork(), { ClipWords(it.title, it.artist, null, it.stationName, "air") }, { listOf(101_000L to "one", 150_000L to "two") },
                { Bitmap.createBitmap(9, 16, Bitmap.Config.ARGB_8888) }, { own }, { true }, {},
            ),
            Dispatchers.Unconfined,
        )
    }
    private val now get() = vm.state.value!!

    private fun open(song: Recording = rec) {
        vm.open(song)
        compose.setContent { val ui by vm.state.collectAsState(); ui?.let { SendWindow(it, vm, recording = true) } }
    }
    @After fun after() = vm.close()

    private fun text(id: Int, vararg with: Any) = context.getString(id, *with)
    /** [foot]: below what is scrolled */
    private fun press(id: Int, vararg with: Any, foot: Boolean = false) { compose.onNodeWithText(text(id, *with)).let { if (foot) it else it.performScrollTo() }.performClick(); compose.waitForIdle() }
    private fun seen(id: Int, vararg with: Any) { compose.onNodeWithText(text(id, *with)).performScrollTo().assertIsDisplayed() }
    private fun gone(id: Int) = assertTrue(compose.onAllNodes(hasText(text(id))).fetchSemanticsNodes().isEmpty())

    /** A finger on the bar goes from one place of the song to another one. */
    private fun drag(from: Long, to: Long) {
        compose.onNodeWithContentDescription(text(R.string.send_start)).performTouchInput {
            fun x(ms: Long) = ClipGrip.AROUND + (width - 2 * ClipGrip.AROUND) * ms / now.songMs
            down(Offset(x(from), centerY))
            for (i in 1..10) moveTo(Offset(x(from) + (x(to) - x(from)) * i / 10, centerY))
            up()
        }
        compose.waitForIdle()
    }
    private fun near(a: Long, b: Long) = assertTrue("$a and $b", abs(a - b) < 6_000)

    @Test fun `the edges and the middle of the piece go with the finger`() {
        open(); press(R.string.send_piece)
        assertEquals(ClipRange(100_000, 30_000), now.range)
        press(R.string.send_seconds, 60)
        drag(160_000, 220_000)
        assertEquals("the beginning stays", 100_000, now.range.startMs)
        near(220_000, now.range.endMs)
        val end = now.range.endMs
        drag(100_000, 40_000)
        near(40_000, now.range.startMs)
        assertEquals("the end stays", end, now.range.endMs)
        val length = now.range.lengthMs
        drag(130_000, 160_000)
        near(70_000, now.range.startMs)
        assertEquals("moved it stays as long", length, now.range.lengthMs)
        compose.onNodeWithContentDescription(text(R.string.send_start)).performSemanticsAction(SemanticsActions.SetProgress) { it(10_000f) }
        assertEquals(10_000, now.range.startMs)
        compose.onNodeWithContentDescription(text(R.string.send_second_on)).performClick()
        assertEquals(11_000, now.range.startMs)
        compose.onNodeWithContentDescription(text(R.string.send_line_on)).performClick()
        assertEquals(100_800, now.range.startMs)
        seen(R.string.send_begins, "one")
        seen(R.string.send_rec_goes)
    }

    @Test fun `a short piece at the very beginning, its end is taken by the knob`() {
        open(); press(R.string.send_piece)
        vm.start(0); compose.waitForIdle()
        drag(32_000, 120_000)
        assertEquals("the beginning stays", 0, now.range.startMs)
        near(118_000, now.range.endMs)
    }

    @Test fun `all of a long broadcast, the limit is told`() {
        open(rec.copy(durationSec = 3_600)); press(R.string.send_piece); press(R.string.send_all)
        assertEquals(600_000, now.range.lengthMs)
        seen(R.string.send_most)
        press(R.string.send_video)
        seen(R.string.clip_long)
        seen(R.string.clip_cost, 201, text(R.string.span_min_sec, 2, 20))
    }

    @Test fun `one's own video, its length and its sound`() {
        open(); press(R.string.send_piece); press(R.string.send_video)
        gone(R.string.clip_by_video)
        press(R.string.clip_night)
        vm.own(own.uri); compose.waitForIdle()
        press(R.string.clip_by_video)
        assertEquals(ClipRange(0, 300_000), now.range)
        seen(R.string.clip_cut)
        press(R.string.clip_wide)
        assertEquals(ClipLook.WIDE, now.scene.look)
        press(R.string.clip_no_song)
        assertEquals(ClipSound.NO_SONG, now.sound)
        seen(R.string.clip_no_song_hint)
        gone(R.string.clip_cut)
        seen(R.string.span_min_sec, 6, 40)
        press(R.string.clip_song)
        press(R.string.clip_remove)
        assertNull(now.own)
    }

    @Test fun `made, saved and closed`() {
        open(); press(R.string.send_piece); press(R.string.send_video); press(R.string.clip_make)
        seen(R.string.clip_ready, "0.0")
        press(R.string.clip_gallery)
        seen(R.string.clip_saved)
        press(R.string.back_caps, foot = true)
        assertEquals(SendUi.Step.VIDEO, now.step)
        problem = ClipProblem.CODEC
        press(R.string.clip_make)
        seen(R.string.clip_no_codec)
        press(R.string.back_caps, foot = true); press(R.string.send_sound)
        assertEquals(SendUi.Step.DONE, now.step)
        compose.onNodeWithText(text(R.string.close)).performClick()
        assertNull(vm.state.value)
    }

    @Test fun `every reason has its words`() = assertEquals(ClipProblem.entries.size, ClipProblem.entries.map(::wordsOf).toSet().size)
}
