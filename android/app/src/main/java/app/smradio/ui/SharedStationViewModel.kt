package app.smradio.ui

import android.content.Intent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.AppContainer
import app.smradio.R
import app.smradio.data.SharedStations
import app.smradio.data.Station
import app.smradio.data.StationFinder
import app.smradio.data.userText
import app.smradio.debug.DebugLog
import app.smradio.playback.StationLink
import app.smradio.text.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The window of a station that came by a link. */
data class SharedStationUi(
    /** null: the address was spoiled on the way */
    val link: StationLink?,
    val station: Station? = null,
    val searching: Boolean = false,
    /** it was looked for everywhere and is not there */
    val missing: Boolean = false,
    /** nobody could be asked */
    val error: UiText? = null,
)

/** "A station was shared with you" (D-228): finds it and offers it. Until a button is pressed nothing of the listener's changes. */
class SharedStationViewModel(private val finder: StationFinder, private val saved: SavedStateHandle) : ViewModel() {
    private val _state = MutableStateFlow<SharedStationUi?>(null)
    val state: StateFlow<SharedStationUi?> = _state.asStateFlow()
    private var search: Job? = null

    init {
        // the window was open when the system took the app out of memory
        saved.get<String>(LINK)?.let(::open)
    }

    fun open(address: String) {
        val link = StationLink.parse(address)
        saved[LINK] = address
        search?.cancel()
        if (link == null) {
            DebugLog.w("Share", "ссылка испорчена: ${address.take(200)}")
            _state.value = SharedStationUi(null)
            return
        }
        val known = finder.known(link)
        DebugLog.i("Share", "открыта ссылка: ${link.id} · ${link.country} · «${link.name}» · ${if (known != null) "есть в каталоге" else "ищу"}")
        _state.value = SharedStationUi(link, known)
        if (known == null) look(link)
    }

    fun retry() { _state.value?.link?.let(::look) }

    private fun look(link: StationLink) {
        search?.cancel()
        _state.value = SharedStationUi(link, searching = true)
        search = viewModelScope.launch {
            _state.value = try {
                val station = finder.find(link)
                DebugLog.i("Share", if (station != null) "найдена: ${station.id} «${station.name}»" else "станции ${link.id} нет")
                SharedStationUi(link, station, missing = station == null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DebugLog.w("Share", "не нашла: ${e.message}")
                SharedStationUi(link, error = e.userText(UiText.res(R.string.error_generic)))
            }
        }
    }

    /** The listener wants the station: it stays in the app, then [use]. */
    fun take(use: (Station) -> Unit) {
        val station = _state.value?.station ?: return
        viewModelScope.launch { finder.keep(station); use(station) }
    }

    fun close() {
        search?.cancel()
        saved.remove<String>(LINK)
        _state.value = null
    }

    companion object {
        private const val LINK = "shared-link"
        private const val TAKEN = "app.smradio.link-taken"

        /**
         * The address in [intent], given out once: the system hands the same intent again after a turn, from the list of
         * recent apps and when it brings the app back into memory ([restored]).
         */
        fun addressOf(intent: Intent?, restored: Boolean): String? {
            val address = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.dataString ?: return null
            if (restored || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
            if (!StationLink.isLink(address) || intent.getBooleanExtra(TAKEN, false)) return null
            intent.putExtra(TAKEN, true)
            return address
        }

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SharedStationViewModel(SharedStations(container.network.catalog), createSavedStateHandle()) }
        }
    }
}
