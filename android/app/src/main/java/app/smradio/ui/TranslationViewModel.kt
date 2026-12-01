package app.smradio.ui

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
    }

    private val _state = MutableStateFlow(TranslationState(language.get()))
    val state: StateFlow<TranslationState> = _state.asStateFlow()

    private var songKey: String? = null
    private var paragraphs: List<String> = emptyList()
    private val jobs = ArrayList<Job>()

    /** translations already made in this session, per song and language: coming back to a song costs nothing */
    private val done = HashMap<String, Map<Int, String>>()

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
        _state.value = TranslationState(code, translated = done["$songKey|$code"].orEmpty())
    }

    private fun translate(indices: List<Int>) {
        val key = songKey
        val lang = _state.value.language
        _state.value = _state.value.let { it.copy(busy = it.busy + indices, error = null) }
        jobs += viewModelScope.launch {
            for (i in indices) {
                try {
                    val text = withContext(io) { translator.translate(paragraphs[i], lang) }
                    if (key != songKey || lang != _state.value.language) return@launch
                    _state.value = _state.value.let { it.copy(translated = it.translated + (i to text), shown = it.shown + i, busy = it.busy - i) }
                    done["$key|$lang"] = _state.value.translated
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    DebugLog.w("Lyrics", "перевод абзаца ${i + 1} на $lang: ${e.message}")
                    _state.value = _state.value.let {
                        it.copy(busy = it.busy - indices.toSet(), error = UiText.res(R.string.lyrics_translate_error, e.userText(UiText.res(R.string.error_generic))))
                    }
                    return@launch
                }
            }
        }
    }

    companion object {
        fun factory(container: AppContainer, context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer { TranslationViewModel(container.translator, PrefsLanguage(context)) }
        }
    }
}

/** The target language in the app's private preferences; Russian until chosen. */
private class PrefsLanguage(context: Context) : TranslationViewModel.LanguagePref {
    private val prefs = context.applicationContext.getSharedPreferences("translation", Context.MODE_PRIVATE)
    override fun get(): String = prefs.getString("language", null) ?: "ru"
    override fun set(code: String) { prefs.edit().putString("language", code).apply() }
}
