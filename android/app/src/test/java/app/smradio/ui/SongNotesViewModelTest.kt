package app.smradio.ui

import app.smradio.ai.SongExplainer
import app.smradio.ai.SongNote
import app.smradio.ai.SongNotesStore
import app.smradio.ai.SongPrompts.Kind
import app.smradio.lyrics.Song
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The meaning and the analysis of a song are asked in the background: the button shows the request is running,
 * then that the answer is ready; closing the screen does not stop it. Answers are kept per song and language.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SongNotesViewModelTest {
    private class FakeExplainer : SongExplainer {
        var calls = 0
        var fail = false
        var gate: CompletableDeferred<Unit>? = null
        override val ready = true
        override suspend fun explain(kind: Kind, song: Song, lyrics: String?, language: String): SongNote {
            calls++
            gate?.await()
            if (fail) throw java.io.IOException("down")
            return SongNote("${kind.id} of ${song.title} in $language #$calls", service = "Fake")
        }
    }

    private class MemoryNotes : SongNotesStore {
        val map = HashMap<String, SongNote>()
        override fun get(key: String) = map[key]
        override fun put(key: String, note: SongNote) { map[key] = note }
    }

    private val dispatcher = UnconfinedTestDispatcher()
    private val explainer = FakeExplainer()
    private val notes = MemoryNotes()
    private var autoOpen = false
    private lateinit var vm: SongNotesViewModel
    private val song = Song("Rihanna", "Umbrella")

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = SongNotesViewModel(explainer, notes, io = dispatcher, autoOpen = { autoOpen })
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private fun key(kind: Kind, lang: String = "ru") = SongNotesViewModel.keyOf(kind, song, lang)

    @Test fun `a request runs in the background and the answer opens on the next tap without asking again`() {
        vm.request(Kind.GIST, song, "lyrics", "ru")
        assertNull(vm.state.value.kind)
        assertTrue(key(Kind.GIST) in vm.state.value.ready)
        vm.request(Kind.GIST, song, "lyrics", "ru")
        assertEquals(Kind.GIST, vm.state.value.kind)
        assertEquals("gist of Umbrella in ru #1", vm.state.value.note?.text)
        assertEquals(1, explainer.calls)
    }

    @Test fun `closing does not stop a request, the button shows it is running`() {
        val gate = CompletableDeferred<Unit>()
        explainer.gate = gate
        vm.request(Kind.DEEP, song, null, "ru")
        assertTrue(key(Kind.DEEP) in vm.state.value.pending)
        vm.close()
        vm.request(Kind.DEEP, song, null, "ru")
        assertEquals(1, explainer.calls)
        gate.complete(Unit)
        assertTrue(key(Kind.DEEP) in vm.state.value.ready)
        assertTrue(vm.state.value.pending.isEmpty())
    }

    @Test fun `with auto open the answer opens by itself when ready`() {
        autoOpen = true
        vm.request(Kind.GIST, song, null, "ru")
        assertEquals(Kind.GIST, vm.state.value.kind)
    }

    @Test fun `answers kept earlier light the buttons of the song`() {
        notes.map[key(Kind.DEEP)] = SongNote("old")
        vm.check(song, "ru")
        assertEquals(setOf(key(Kind.DEEP)), vm.state.value.ready)
    }

    @Test fun `another language is a new answer, ask again replaces the kept one`() {
        vm.request(Kind.GIST, song, null, "ru")
        vm.request(Kind.GIST, song, null, "en")
        assertEquals(2, explainer.calls)
        vm.request(Kind.GIST, song, null, "en")
        vm.again()
        assertEquals(3, explainer.calls)
        assertEquals("gist of Umbrella in en #3", notes.map[key(Kind.GIST, "en")]?.text)
    }

    @Test fun `a failure marks the button, a tap shows why, and is not kept`() {
        explainer.fail = true
        vm.request(Kind.DEEP, song, null, "ru")
        assertNotNull(vm.state.value.failed[key(Kind.DEEP)])
        vm.request(Kind.DEEP, song, null, "ru")
        assertEquals(Kind.DEEP, vm.state.value.kind)
        assertNotNull(vm.state.value.error)
        assertEquals(0, notes.map.size)
    }
}
