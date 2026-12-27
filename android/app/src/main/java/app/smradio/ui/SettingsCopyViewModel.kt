package app.smradio.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.copy.SettingsCopies
import app.smradio.copy.SettingsCopy
import app.smradio.debug.DebugLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the window of the copy shows. */
sealed interface CopyUi {
    data object Saved : CopyUi
    /** the file could not be written, or the settings could not be kept */
    data object NotSaved : CopyUi
    /** nothing is replaced before a button */
    data class Offer(val copy: SettingsCopy) : CopyUi
    data class Wrong(val why: SettingsCopy.Wrong) : CopyUi
    /** the chosen file could not be opened */
    data object NotOpened : CopyUi
    /** the app starts anew for this, a recording would break off */
    data object Recording : CopyUi
    data class Done(val said: SettingsCopies.Said) : CopyUi
}

/** The copy of the settings: into a file of the listener's and back (D-236). */
class SettingsCopyViewModel(
    private val copies: SettingsCopies,
    /** a song or a broadcast is being recorded */
    private val records: () -> Boolean,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _state = MutableStateFlow<CopyUi?>(null)
    val state: StateFlow<CopyUi?> = _state.asStateFlow()
    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    init {
        viewModelScope.launch {
            val said = withContext(io) { _canUndo.value = copies.canUndo; copies.toSay() } ?: return@launch
            _state.value = CopyUi.Done(said)
        }
    }

    /** [write] puts the text where the listener has chosen. */
    fun save(write: (String) -> Unit) = work(CopyUi.NotSaved) {
        val text = copies.file() ?: return@work CopyUi.NotSaved
        write(text)
        DebugLog.i(SettingsCopies.TAG, "копия сохранена: ${text.length / 1024} КБ")
        CopyUi.Saved
    }

    /** [read] gives the chosen file; null: it is bigger than any copy. */
    fun look(read: () -> String?) = work(CopyUi.NotOpened) {
        when (val r = read()?.let(copies::read) ?: SettingsCopy.Read.Bad(SettingsCopy.Wrong.TOO_BIG)) {
            is SettingsCopy.Read.Bad -> { DebugLog.w(SettingsCopies.TAG, "файл не подходит: ${r.why}"); CopyUi.Wrong(r.why) }
            is SettingsCopy.Read.Good -> { DebugLog.i(SettingsCopies.TAG, "в файле: ${r.copy.version}, значений ${r.copy.values.size}"); CopyUi.Offer(r.copy) }
        }
    }

    fun restore(restart: () -> Unit) {
        val copy = (_state.value as? CopyUi.Offer)?.copy ?: return
        if (records()) { _state.value = CopyUi.Recording; return }
        work(CopyUi.NotSaved) { copies.leave(copy); withContext(Dispatchers.Main) { restart() }; null }
    }

    fun undo(restart: () -> Unit) {
        if (records()) { _state.value = CopyUi.Recording; return }
        work(CopyUi.NotSaved) { if (copies.leaveBefore()) withContext(Dispatchers.Main) { restart() }; null }
    }

    fun close() {
        if (_state.value is CopyUi.Done) copies.heard()
        _state.value = null
    }

    private fun work(failed: CopyUi, what: suspend () -> CopyUi?) {
        viewModelScope.launch {
            _state.value = try {
                withContext(io) { what() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DebugLog.e(SettingsCopies.TAG, "не вышло: ${e.javaClass.simpleName} ${e.message}")
                failed
            }
        }
    }

    companion object {
        fun factory(app: app.smradio.App): ViewModelProvider.Factory = viewModelFactory { initializer { SettingsCopyViewModel(app.copies, { app.container.recording.busy }) } }
    }
}
