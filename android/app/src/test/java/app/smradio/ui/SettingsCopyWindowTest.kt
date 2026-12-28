package app.smradio.ui

import android.app.Application
import android.net.Uri
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import app.smradio.alarm.AlarmStore
import app.smradio.copy.SettingsCopies
import app.smradio.copy.SettingsCopy
import app.smradio.text.LanguageChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

/** The way of the copy through the windows: nothing is replaced without a button (D-236). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "ru-w384dp-h832dp")
class SettingsCopyWindowTest {
    @get:Rule val compose = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val alarms by lazy { AlarmStore(app) }
    private val copies = SettingsCopies(app, { alarms }, { LanguageChoice(app) })
    private var records = false
    private var restarts = 0

    /** [test] with the threads of the view model held in the hand */
    private fun held(test: (SettingsCopyViewModel) -> Unit) {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try { test(vm()) } finally { Dispatchers.resetMain() }
    }

    private fun vm() = SettingsCopyViewModel(copies, { records }, Dispatchers.Unconfined)
    private fun await(vm: SettingsCopyViewModel, what: String, that: (CopyUi?) -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!that(vm.state.value)) { assertTrue("$what: ${vm.state.value}", System.currentTimeMillis() < end); Thread.sleep(5) }
    }

    @Test fun `saved, looked at, restored after a new start, undone`() = held { vm ->
        var file = ""
        vm.save { file = it }
        await(vm, "saved") { it == CopyUi.Saved }
        vm.look { file }
        await(vm, "offer") { it is CopyUi.Offer }
        assertEquals("nothing yet", 0, restarts)
        vm.restore { restarts++ }
        await(vm, "restart") { restarts == 1 }
        copies.applyPending()
        val next = vm()
        await(next, "said") { it == CopyUi.Done(SettingsCopies.Said.RESTORED) }
        assertTrue(next.canUndo.value)
        next.undo { restarts++ }
        await(next, "restart") { restarts == 2 }
        copies.applyPending()
        val last = vm()
        await(last, "said") { it == CopyUi.Done(SettingsCopies.Said.UNDONE) }
        last.close()
        assertNull(vm().state.value)
    }

    @Test fun `while something is recorded the app does not start anew`() = held { vm ->
        val file = runBlocking { copies.file()!! }
        vm.look { file }
        await(vm, "offer") { it is CopyUi.Offer }
        records = true
        vm.restore { restarts++ }
        assertEquals(CopyUi.Recording, vm.state.value)
        vm.undo { restarts++ }
        assertEquals(0, restarts)
        copies.applyPending()
        assertNull("nothing was left for the next start", copies.toSay())
    }

    @Test fun `a wrong file and a place that takes nothing are told`() = held { vm ->
        vm.look { "hello" }
        await(vm, "alien") { it == CopyUi.Wrong(SettingsCopy.Wrong.ALIEN) }
        vm.look { null }
        await(vm, "big") { it == CopyUi.Wrong(SettingsCopy.Wrong.TOO_BIG) }
        vm.look { throw IOException("gone") }
        await(vm, "gone") { it == CopyUi.NotOpened }
        vm.save { throw IOException("full") }
        await(vm, "full") { it == CopyUi.NotSaved }
        vm.restore { restarts++ }
        assertEquals(0, restarts)
    }

    @Test fun `no more is read than a copy can be`() {
        val uri: Uri = "content://files/1".toUri()
        fun has(stream: InputStream) = shadowOf(app.contentResolver).registerInputStream(uri, stream)
        has(ByteArrayInputStream("Ж".toByteArray()))
        assertEquals("Ж", CopyFile.read(app, uri))
        var given = 0L
        has(object : InputStream() {
            override fun read() = 'a'.code
            override fun read(b: ByteArray, off: Int, len: Int): Int { given += len; return len }
        })
        assertNull(CopyFile.read(app, uri))
        assertTrue("$given", given < SettingsCopy.MOST_BYTES + 100_000L)
    }

    @Test fun `the window says what is in the file, and that it replaces the settings`() {
        val events = mutableListOf<String>()
        val copy = SettingsCopy("0.8.0", 1_766_900_000_000, mapOf("settings.favorites" to setOf("a", "b")))
        compose.setContent { CopyWindow(CopyUi.Offer(copy), { events += "restore" }, { events += "undo" }, { events += "close" }) }
        compose.onNodeWithText("декабря 2025", substring = true).assertExists()
        compose.onNodeWithText("версия 0.8.0", substring = true).assertExists()
        compose.onNodeWithText("• Избранное: 2", substring = true).assertExists()
        assertFalse(compose.onAllNodes(androidx.compose.ui.test.hasText("Свои станции", substring = true)).fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithText("Это заменит нынешние настройки", substring = true).assertExists()
        compose.onNodeWithText("ВОССТАНОВИТЬ").performClick()
        compose.onNodeWithText("ПОЗЖЕ").performClick()
        assertEquals(listOf("restore", "close"), events)
    }

    @Test fun `after the restore it can be undone at once`() {
        val events = mutableListOf<String>()
        compose.setContent { CopyWindow(CopyUi.Done(SettingsCopies.Said.RESTORED), {}, { events += "undo" }, { events += "close" }) }
        compose.onNodeWithText("ОТМЕНИТЬ").performClick()
        compose.onNodeWithText("ПОНЯТНО").performClick()
        assertEquals(listOf("undo", "close"), events)
    }

    @Test fun `the row in the settings`() {
        val events = mutableListOf<String>()
        compose.setContent { androidx.compose.foundation.layout.Column { CopySettings(CopyButtons({ events += "save" }, { events += "restore" }, { events += "undo" })) } }
        for (name in listOf("СОХРАНИТЬ", "ВОССТАНОВИТЬ", "ОТМЕНИТЬ ВОССТАНОВЛЕНИЕ")) compose.onNodeWithText(name).performClick()
        assertEquals(listOf("save", "restore", "undo"), events)
        compose.onNodeWithText("Записей в нём нет", substring = true).assertExists()
    }
}
