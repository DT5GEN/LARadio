package app.smradio.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.smradio.AppContainer
import app.smradio.R
import app.smradio.data.ProxyConfig
import app.smradio.data.RoutingControl
import app.smradio.debug.DebugLog
import app.smradio.text.UiText
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Hidden routing screen and country rules (seven taps on the version line in the settings). */
class RoutingViewModel(
    private val routing: RoutingControl,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    val config: StateFlow<ProxyConfig> = routing.config

    private val _tests = MutableStateFlow<Map<Int, UiText>>(emptyMap())
    /** test verdict per profile index */
    val tests: StateFlow<Map<Int, UiText>> = _tests.asStateFlow()

    fun setMode(m: Int) = routing.setMode(m)
    fun setCountryLock(id: String, on: Boolean) = routing.setLocked(id, on)

    /** Returns the report shown on the screen. */
    fun importLinks(name: String, text: String): UiText = routing.importText(text, name).text()

    fun remove(i: Int) {
        routing.remove(i)
        _tests.value = emptyMap() // indices shifted, old verdicts would point at other profiles
    }

    fun test(i: Int) {
        _tests.update { it + (i to UiText.res(R.string.proxy_testing)) }
        viewModelScope.launch(io) {
            val r = routing.test(i)
            DebugLog.i("Route", "проверка прокси ${i + 1}: $r")
            _tests.update { it + (i to r) }
        }
    }

    fun testAll() = config.value.profiles.indices.forEach { test(it) }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { RoutingViewModel(container.network.proxy) }
        }
    }
}
