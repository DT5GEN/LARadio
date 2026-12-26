package app.smradio.ui

import app.smradio.text.Language
import androidx.core.content.edit
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.AppContainer
import app.smradio.R
import app.smradio.data.userText
import app.smradio.debug.DebugLog
import app.smradio.lyrics.Translator
import app.smradio.text.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Translations of the current song's paragraphs into [language]; [shown] are the paragraphs displayed translated. */
data class TranslationState(
    val language: String,
    val translated: Map<Int, String> = emptyMap(),
    val shown: Set<Int> = emptySet(),
    val busy: Set<Int> = emptySet(),
    val error: UiText? = null,
    /** [TranslationViewModel.ENGINE_DEVICE] (ML Kit on the phone) or [TranslationViewModel.ENGINE_AI] */
    val engine: String = TranslationViewModel.ENGINE_DEVICE,
    /** show how translation works (the first times only) */
    val hint: Boolean = false,
)

/**
 * Translation of lyrics by paragraph, for learning a language: a tap on a paragraph shows its translation, the
 * next tap the original again, so one sees which words mean what. "All" does the whole song. Each paragraph is
 * translated once per song and language.
 */
class TranslationViewModel(
    private val translator: Translator,
    private val language: LanguagePref,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    /** The chosen target language, kept between launches. */
    interface LanguagePref {
        fun get(): String
        fun set(code: String)
        fun engine(): String = ENGINE_DEVICE
        fun setEngine(engine: String) {}
        fun hintsShown(): Int = MAX_HINTS
        fun setHintsShown(n: Int) {}
    }

    private var songKey: String? = null
    private var paragraphs: List<String> = emptyList()
    private val jobs = ArrayList<Job>()

    /** translations already made in this session, per song, language and engine: coming back to a song costs nothing */
    private val done = HashMap<String, Map<Int, String>>()

    private val _state = MutableStateFlow(fresh(language.get()))
    val state: StateFlow<TranslationState> = _state.asStateFlow()


    /** The song on screen and its paragraphs; a different song starts with its originals. */
    fun bind(songKey: String, paragraphs: List<String>) {
        if (songKey == this.songKey && paragraphs == this.paragraphs) return
        this.songKey = songKey
        this.paragraphs = paragraphs
        reset(_state.value.language)
    }

    fun toggle(i: Int) {
        if (i !in paragraphs.indices) return
        val s = _state.value
        when {
            i in s.shown -> _state.value = s.copy(shown = s.shown - i)
            i in s.translated -> _state.value = s.copy(shown = s.shown + i, error = null)
            i !in s.busy -> translate(listOf(i))
        }
    }

    /** Everything translated, or everything back to the original when it already is. */
    fun toggleAll() {
        val s = _state.value
        if (paragraphs.isNotEmpty() && s.shown.size == paragraphs.size) {
            _state.value = s.copy(shown = emptySet())
            return
        }
        _state.value = s.copy(shown = s.shown + s.translated.keys, error = null)
        val missing = paragraphs.indices.filter { it !in s.translated && it !in s.busy }
        if (missing.isNotEmpty()) translate(missing)
    }

    fun setLanguage(code: String) {
        language.set(code)
        reset(code)
    }

    private fun reset(code: String) {
        jobs.forEach { it.cancel() }
        jobs.clear()
        _state.value = fresh(code)
    }

    private fun fresh(code: String): TranslationState {
        val engine = language.engine()
        return TranslationState(code, translated = done["$songKey|$code|$engine"].orEmpty(), engine = engine, hint = language.hintsShown() < MAX_HINTS)
    }

    /** On the phone or by an AI service; each keeps its own translations. */
    fun setEngine(engine: String) {
        if (engine == language.engine()) return
        language.setEngine(engine)
        reset(_state.value.language)
    }

    /** The screen showed the hint once more. */
    fun hintShown() {
        val n = language.hintsShown() + 1
        language.setHintsShown(n)
        if (n >= MAX_HINTS) _state.value = _state.value.copy(hint = false)
    }

    private fun worked() {
        if (language.hintsShown() < MAX_HINTS) language.setHintsShown(MAX_HINTS)
    }

    private fun translate(indices: List<Int>) {
        val key = songKey
        val lang = _state.value.language
        val engine = _state.value.engine
        _state.value = _state.value.let { it.copy(busy = it.busy + indices, error = null) }
        // an AI service gets the paragraphs in a few requests (limits are per request); ML Kit one by one, so the
        // first paragraphs appear while the rest is still being translated
        val groups = if (engine == ENGINE_AI) indices.chunked(AI_GROUP) else indices.map { listOf(it) }
        jobs += viewModelScope.launch {
            for (group in groups) {
                try {
                    val texts = withContext(io) { translator.translateMany(group.map { paragraphs[it] }, lang) }
                    if (key != songKey || lang != _state.value.language || engine != _state.value.engine) return@launch
                    val got = group.zip(texts).toMap()
                    _state.value = _state.value.let { it.copy(translated = it.translated + got, shown = it.shown + group, busy = it.busy - group.toSet(), hint = false) }
                    done["$key|$lang|$engine"] = _state.value.translated
                    worked()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    DebugLog.w("Lyrics", "перевод абзацев ${group.map { it + 1 }} на $lang ($engine): ${e.message}")
                    _state.value = _state.value.let {
                        it.copy(busy = it.busy - indices.toSet(), error = UiText.res(R.string.lyrics_translate_error, e.userText(UiText.res(R.string.error_generic))))
                    }
                    return@launch
                }
            }
        }
    }

    companion object {
        const val ENGINE_DEVICE = "device"
        const val ENGINE_AI = "ai"
        const val MAX_HINTS = 2
        /** paragraphs per request to an AI service */
        const val AI_GROUP = 12

        fun factory(container: AppContainer, context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val prefs = PrefsLanguage(context)
                TranslationViewModel(app.smradio.ai.SwitchingTranslator(container.songs.translator, container.songs.aiTranslator) { prefs.engine() == ENGINE_AI }, prefs)
            }
        }
    }
}

/** The target language in the app's private preferences; that of the interface until another is chosen (also read by the notification's TXT). */
internal class PrefsLanguage(private val context: Context) : TranslationViewModel.LanguagePref {
    private val prefs = context.applicationContext.getSharedPreferences("translation", Context.MODE_PRIVATE)
    /** The phone cannot translate into Kazakh, only an AI service can: until Kazakh is chosen for it, into Russian. */
    override fun get(): String = prefs.getString("language", null) ?: Language.of(context).takeIf { it != Language.KK }?.tag ?: Language.RU.tag
    override fun set(code: String) { prefs.edit { putString("language", code) } }
    override fun engine(): String = prefs.getString("engine", null) ?: TranslationViewModel.ENGINE_DEVICE
    override fun setEngine(engine: String) { prefs.edit { putString("engine", engine) } }
    override fun hintsShown(): Int = prefs.getInt("hints", 0)
    override fun setHintsShown(n: Int) { prefs.edit { putInt("hints", n) } }
}
