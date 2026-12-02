package app.smradio.ui

import app.smradio.lyrics.Translator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Translation of lyrics by paragraph: one tap shows the translation, the next one the original again. */
@OptIn(ExperimentalCoroutinesApi::class)
class TranslationViewModelTest {
    private class FakeTranslator : Translator {
        val asked = mutableListOf<Pair<String, String>>()
        var fail = false
        override suspend fun translate(text: String, to: String): String {
            asked += text to to
            if (fail) throw java.io.IOException("no model")
            return text.lines().joinToString("\n") { "[$to] $it" }
        }
    }

    private class FakeLanguage(var code: String = "ru") : TranslationViewModel.LanguagePref {
        var engineSaved = TranslationViewModel.ENGINE_DEVICE
        var hints = 0
        override fun get() = code
        override fun set(code: String) { this.code = code }
        override fun engine() = engineSaved
        override fun setEngine(engine: String) { engineSaved = engine }
        override fun hintsShown() = hints
        override fun setHintsShown(n: Int) { hints = n }
    }

    private val dispatcher = UnconfinedTestDispatcher()
    private val translator = FakeTranslator()
    private val language = FakeLanguage()
    private lateinit var vm: TranslationViewModel
    private val paragraphs = listOf("You have my heart\nAnd we'll never be worlds apart", "Ella ella\neh eh eh")

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        vm = TranslationViewModel(translator, language, io = dispatcher)
        vm.bind("rihanna|umbrella", paragraphs)
    }

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `a tap translates the paragraph and shows it`() {
        vm.toggle(1)
        assertEquals(setOf(1), vm.state.value.shown)
        assertEquals("[ru] Ella ella\n[ru] eh eh eh", vm.state.value.translated[1])
    }

    @Test fun `the next tap shows the original, the third the translation again without asking twice`() {
        vm.toggle(1)
        vm.toggle(1)
        assertTrue(vm.state.value.shown.isEmpty())
        vm.toggle(1)
        assertEquals(setOf(1), vm.state.value.shown)
        assertEquals(1, translator.asked.size)
    }

    @Test fun `translate all shows every paragraph, the second press the originals`() {
        vm.toggleAll()
        assertEquals(setOf(0, 1), vm.state.value.shown)
        vm.toggleAll()
        assertTrue(vm.state.value.shown.isEmpty())
        assertEquals(2, translator.asked.size)
    }

    @Test fun `another language drops the old translations and is remembered`() {
        vm.toggle(0)
        vm.setLanguage("es")
        assertTrue(vm.state.value.shown.isEmpty() && vm.state.value.translated.isEmpty())
        assertEquals("es", language.code)
        vm.toggle(0)
        assertEquals("es", translator.asked.last().second)
    }

    @Test fun `another song starts with its originals`() {
        vm.toggle(0)
        vm.bind("drake|nokia", listOf("Pick up the phone"))
        assertTrue(vm.state.value.shown.isEmpty() && vm.state.value.translated.isEmpty())
    }

    @Test fun `binding the same song again keeps its translations`() {
        vm.toggle(0)
        vm.bind("rihanna|umbrella", paragraphs)
        assertEquals(setOf(0), vm.state.value.shown)
    }

    @Test fun `coming back to a song shows its originals but does not translate again`() {
        vm.toggle(0)
        vm.bind("drake|nokia", listOf("Pick up the phone"))
        vm.bind("rihanna|umbrella", paragraphs)
        assertTrue(vm.state.value.shown.isEmpty())
        vm.toggle(0)
        assertEquals(setOf(0), vm.state.value.shown)
        assertEquals(1, translator.asked.size)
    }

    @Test fun `a failed translation says so and the original stays`() {
        translator.fail = true
        vm.toggle(0)
        assertNotNull(vm.state.value.error)
        assertFalse(0 in vm.state.value.shown)
        assertTrue(vm.state.value.busy.isEmpty())
    }

    @Test fun `another engine starts from the originals, keeps its own translations and is remembered`() {
        vm.toggle(0)
        vm.setEngine(TranslationViewModel.ENGINE_AI)
        assertEquals(TranslationViewModel.ENGINE_AI, language.engineSaved)
        assertEquals(TranslationViewModel.ENGINE_AI, vm.state.value.engine)
        assertTrue(vm.state.value.translated.isEmpty())
        vm.setEngine(TranslationViewModel.ENGINE_DEVICE)
        assertEquals(setOf(0), vm.state.value.translated.keys)
    }

    @Test fun `the hint is shown twice at most and never after a translation worked`() {
        assertTrue(vm.state.value.hint)
        vm.hintShown()
        vm.hintShown()
        assertFalse(vm.state.value.hint)
        language.hints = 0
        val fresh = TranslationViewModel(translator, language, io = dispatcher)
        fresh.bind("rihanna|umbrella", paragraphs)
        fresh.toggle(0)
        assertFalse(fresh.state.value.hint)
    }
}
