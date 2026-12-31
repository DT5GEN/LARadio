package app.smradio.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.debug.DebugLog
import app.smradio.lyrics.PrefsRecOffsets
import app.smradio.lyrics.RecOffsets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lyrics read along with a saved recording: the offset of each recording, set by a hold on the sung line or the buttons. */
class ListenViewModel(private val store: RecOffsets) : ViewModel() {
    private val _offsets = MutableStateFlow(store.all())
    val offsets: StateFlow<Map<String, Long>> = _offsets.asStateFlow()

    /** They may have been set on another screen. */
    fun refresh() { _offsets.value = store.all() }

    fun shift(recordingId: String, deltaMs: Long) = set(recordingId, (_offsets.value[recordingId] ?: 0L) + deltaMs)

    fun set(recordingId: String, offsetMs: Long) {
        val v = offsetMs.coerceIn(-MAX_MS, MAX_MS)
        _offsets.value = _offsets.value + (recordingId to v)
        store.save(recordingId, v)
        DebugLog.i("Lyrics", "сдвиг записи $recordingId: $v мс")
    }

    /** These recordings have got a text with other times: the shift found for the old one is wrong. */
    fun forget(recordingIds: Set<String>) {
        val gone = _offsets.value.filterKeys { it in recordingIds }
        if (gone.isEmpty()) return
        _offsets.value = _offsets.value - gone.keys
        store.remove(gone.keys)
        DebugLog.i("Lyrics", "выбран другой текст, прежний сдвиг записи снят: " + gone.entries.joinToString { "${it.key}: ${it.value} мс" })
    }

    companion object {
        /** a recording may begin near the end of the song */
        const val MAX_MS = 600_000L

        fun factory(context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer { ListenViewModel(PrefsRecOffsets(context)) }
        }
    }
}
