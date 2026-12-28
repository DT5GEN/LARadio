package app.smradio.playback

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.net.toUri
import app.smradio.playback.OpenedFiles.Look
import app.smradio.playback.rec.Recording
import app.smradio.ui.OpenedFilesViewModel
import app.smradio.ui.OpenedFilesWindow
import app.smradio.ui.recordingLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Audio files of the listener's own, handed over by another app (D-237). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru")
class OpenedFilesTest {
    @get:Rule val compose = createComposeRule()

    private val looks = mapOf(
        "content://a/1" to Look.Good("one.mp3", 100, 200_900, " Song ", "Singer"),
        "content://a/2" to Look.Good("Some_Band - Some Song.mp3", 200, 100_000),
        "content://b/1" to Look.Good("one.mp3", 100, 200_900, "Song", "Singer"),
        "content://a/lost" to Look.Lost, "content://a/text" to Look.NotAudio,
        "content://a/pipe" to Look.Good("voice.ogg", 0, 0),
    )
    private val files = OpenedFiles(now = { 5 }) { looks.getValue(it) }

    @Test fun `the title and the singer are of the tags, else the name of the file`() {
        val (one, two) = files.open(listOf("content://a/1", "content://a/2")).files
        assertEquals(listOf("Song", "Singer", "one.mp3", "content://a/1"), listOf(one.title, one.artist, one.fileName, one.uri))
        assertEquals(200, one.durationSec)
        assertEquals("Some Band - Some Song", two.title)
        assertNull(two.artist)
        assertEquals("the page of the text names the file", "one.mp3", recordingLabel(one))
    }

    @Test fun `the number on the disk is not a part of the title`() {
        fun title(tag: String) = OpenedFiles(look = { Look.Good("x.mp3", 1, 1, tag) }).open(listOf("content://a/1")).files.single().title
        for ((tag, title) in listOf("05_Ходят кони" to "Ходят кони", "05. Song" to "Song", "12 - Song" to "Song", "99 Luftballons" to "99 Luftballons", "21.12" to "21.12", "1999" to "1999")) assertEquals(title, title(tag))
    }

    @Test fun `the same file from another address is the same one, at the new address`() {
        val before = files.open(listOf("content://a/1", "content://a/2")).files.first()
        val again = files.open(listOf("content://b/1")).files.single()
        assertEquals(before.id, again.id)
        assertEquals(listOf("content://b/1", "content://a/2"), files.items.value.map { it.uri })
    }

    @Test fun `it is never one to put back after a restart`() {
        val id = MediaIds.recording(files.open(listOf("content://a/1")).files.single().id)
        assertTrue(MediaIds.isRecording(id) && MediaIds.isOpened(id))
        assertFalse(MediaIds.isOpened(MediaIds.recording("1766")) || MediaIds.isOpened("open-1") || MediaIds.isOpened(null))
    }

    @Test fun `without a length the text is not matched by it`() = assertTrue(files.open(listOf("content://a/pipe")).files.single().partial)

    @Test fun `what cannot be read is told apart`() {
        val r = files.open(listOf("content://a/lost", "content://a/text", "content://a/1", "content://a/1"))
        assertEquals(Triple(1, 1, 1), Triple(r.files.size, r.lost, r.notAudio))
    }

    private fun ask(intent: Intent, restored: Boolean = false) = OpenedFiles.asked(intent, restored, "app.smradio")

    @Test fun `one file to open, given out once`() {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType("content://a/1".toUri(), "audio/mpeg")
        assertNull(ask(i, restored = true))
        assertEquals(listOf("content://a/1"), ask(i))
        assertNull(ask(i))
        assertNull(ask(Intent(Intent.ACTION_VIEW, "content://a/1".toUri()).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)))
    }

    @Test fun `files that are shared, in their order`() {
        assertEquals(listOf("content://a/2"), ask(Intent(Intent.ACTION_SEND).setType("audio/mpeg").putExtra(Intent.EXTRA_STREAM, "content://a/2".toUri())))
        val many = arrayListOf<Uri>("content://a/2".toUri(), "content://a/1".toUri())
        assertEquals(listOf("content://a/2", "content://a/1"), ask(Intent(Intent.ACTION_SEND_MULTIPLE).setType("audio/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, many)))
        val clip = Intent(Intent.ACTION_SEND).setType("audio/*").apply { clipData = ClipData.newRawUri("", "content://a/1".toUri()) }
        assertEquals(listOf("content://a/1"), ask(clip))
    }

    @Test fun `a link of a station and the usual start are not files`() {
        assertNull(ask(Intent(Intent.ACTION_MAIN)))
        assertNull(ask(Intent(Intent.ACTION_VIEW, "https://dt5gen.github.io/LARadio/s/?id=a".toUri())))
    }

    @Test fun `the app's own files are not to be had from outside, nor a bare path`() {
        fun send(uri: String) = ask(Intent(Intent.ACTION_SEND).setType("audio/*").putExtra(Intent.EXTRA_STREAM, uri.toUri()))
        for (uri in listOf("content://app.smradio.logs/x", "content://app.smradio/x", "content://0@app.smradio.logs/x", "file:///data/data/app.smradio/files/ai.json")) assertEquals(uri, emptyList<String>(), send(uri))
        assertEquals(1, send("content://app.smradiofan/x")?.size)
    }

    @Test fun `a file that is not there is lost, not a crash`() {
        assertEquals(Look.Lost, OpenedFiles.lookIn(RuntimeEnvironment.getApplication())("content://nobody/1"))
    }

    @Test fun `the good ones play, the rest is told in words`() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val vm = OpenedFilesViewModel(files, UnconfinedTestDispatcher())
            val played = mutableListOf<Recording>()
            vm.open(listOf("content://a/2", "content://a/1")) { played += it }
            assertEquals(listOf("content://a/2", "content://a/1"), played.map { it.uri })
            assertNull(vm.problem.value)
            vm.open(listOf("content://a/1", "content://a/text")) {}
            assertEquals(1, vm.problem.value?.notAudio)
            vm.close()
            assertNull(vm.problem.value)
            vm.open(emptyList()) { error("nothing to play") }
            assertEquals(1, vm.problem.value?.lost)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test fun `the window says why`() {
        var closed = 0
        compose.setContent { OpenedFilesWindow(OpenedFiles.Result(emptyList(), notAudio = 1)) { closed++ } }
        compose.onNodeWithText("Это не звук, или телефон не знает такого формата.").assertExists()
        compose.onNodeWithText("ЗАКРЫТЬ").performClick()
        assertEquals(1, closed)
    }
}
