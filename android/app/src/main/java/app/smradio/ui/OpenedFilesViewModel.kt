package app.smradio.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.AppContainer
import app.smradio.R
import app.smradio.debug.DebugLog
import app.smradio.playback.OpenedFiles
import app.smradio.playback.rec.Recording
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The files another app asks to play: they are looked into, played, and what cannot be is told ([problem]). */
class OpenedFilesViewModel(private val files: OpenedFiles, private val io: CoroutineDispatcher = Dispatchers.IO) : ViewModel() {
    private val _problem = MutableStateFlow<OpenedFiles.Result?>(null)
    /** something was not opened; null: nothing to say */
    val problem: StateFlow<OpenedFiles.Result?> = _problem.asStateFlow()

    fun open(uris: List<String>, play: (List<Recording>) -> Unit) {
        viewModelScope.launch {
            val r = if (uris.isEmpty()) OpenedFiles.Result(emptyList(), lost = 1) else withContext(io) { files.open(uris) }
            DebugLog.i("Open", "свои файлы: прислано ${uris.size}, играю ${r.files.size}, нет доступа ${r.lost}, не звук ${r.notAudio}")
            _problem.value = r.takeIf { it.lost + it.notAudio > 0 }
            if (r.files.isNotEmpty()) play(r.files)
        }
    }

    fun close() { _problem.value = null }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory { initializer { OpenedFilesViewModel(container.recording.opened) } }
    }
}

/** Why a file does not play. */
@Composable
internal fun OpenedFilesWindow(result: OpenedFiles.Result, onClose: () -> Unit) = RetroDialog(
    onDismissRequest = onClose,
    text = {
        val some = result.lost + result.notAudio
        Said(
            when {
                result.files.isNotEmpty() -> stringResource(R.string.file_some, some)
                result.lost > 0 -> stringResource(R.string.file_lost)
                else -> stringResource(R.string.file_unread)
            },
            warn = true,
        )
    },
    confirmButton = { WindowWord(stringResource(R.string.close), onClose) },
)
