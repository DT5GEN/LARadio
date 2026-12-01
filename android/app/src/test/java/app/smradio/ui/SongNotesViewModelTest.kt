package app.smradio.ui

import app.smradio.ai.SongExplainer
import app.smradio.ai.SongNote
import app.smradio.ai.SongNotesStore
import app.smradio.ai.SongPrompts.Kind
import app.smradio.lyrics.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** The meaning and the analysis of a song: asked once, kept with the song, shown again from the phone. */
@OptIn(ExperimentalCoroutinesApi::class)
class SongNotesViewModelTest {
    private class FakeExplainer : SongExplainer {
        var calls = 0
        var fail = false
        override val ready = true
        override suspend fun explain(kind: Kind, song: Song, lyrics: String?, language: String): SongNote {
            calls++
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
    private lateinit var vm: SongNotesViewModel
    private val song = Song("Rihanna", "Umbrella")

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = SongNotesViewModel(explainer, notes, io = dispatcher)
    }

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `the answer is shown and kept`() {
        vm.show(Kind.GIST, song, "lyrics", "ru")
        assertEquals("gist of Umbrella in ru #1", vm.state.value.note?.text)
        assertEquals(1, notes.map.size)
    }

    @Test fun `opening it again takes the kept answer without asking`() {
        vm.show(Kind.GIST, song, null, "ru")
        vm.close()
        assertNull(vm.state.value.kind)
        vm.show(Kind.GIST, song, null, "ru")
        assertEquals(1, explainer.calls)
        assertEquals(Kind.GIST, vm.state.value.kind)
    }

    @Test fun `another language or the other kind is a new answer, ask again replaces the kept one`() {
        vm.show(Kind.GIST, song, null, "ru")
        vm.show(Kind.GIST, song, null, "en")
        vm.show(Kind.DEEP, song, null, "en")
        assertEquals(3, explainer.calls)
        vm.again()
        assertEquals("deep of Umbrella in en #4", vm.state.value.note?.text)
        assertEquals(3, notes.map.size)
    }

    @Test fun `a failure says so and is not kept`() {
        explainer.fail = true
        vm.show(Kind.DEEP, song, null, "ru")
        assertNotNull(vm.state.value.error)
        assertEquals(false, vm.state.value.busy)
        assertEquals(0, notes.map.size)
    }
}
