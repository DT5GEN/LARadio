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
import app.smradio.text.UiText
import app.smradio.weather.City
import app.smradio.weather.Glass
import app.smradio.weather.OpenMeteoSource
import app.smradio.weather.SharedWeatherPrefs
import app.smradio.weather.TestWeather
import app.smradio.weather.Weather
import app.smradio.weather.WeatherInterval
import app.smradio.weather.WeatherPrefs
import app.smradio.weather.WeatherSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [glass]: what the frost and fog layer shows — from the test weather if one is set, else from the real one. */
data class WeatherUi(
    val enabled: Boolean,
    val city: City,
    val intervalMin: Int,
    val weather: Weather? = null,
    val test: TestWeather? = null,
    val glass: Glass = Glass.CLEAR,
    val error: UiText? = null,
    val results: List<City> = emptyList(),
    val searching: Boolean = false,
)

/**
 * The weather: shown in the bottom right corner (tap and hold: the week ahead) and used by the "weather glass".
 * Fetched at once and then every [WeatherPrefs.intervalMin] minutes while switched on.
 */
class WeatherViewModel(
    private val source: WeatherSource,
    private val prefs: WeatherPrefs,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _state = MutableStateFlow(WeatherUi(prefs.enabled, prefs.city, prefs.intervalMin, test = prefs.test).withGlass())
    val state: StateFlow<WeatherUi> = _state.asStateFlow()

    private var loop: Job? = null
    private var searchJob: Job? = null

    init { restart() }

    private fun WeatherUi.withGlass() = copy(glass = test?.let { Glass.of(it) } ?: weather?.now?.let { Glass.of(it) } ?: Glass.CLEAR)

    private fun restart() {
        loop?.cancel()
        if (!prefs.enabled) return
        loop = viewModelScope.launch {
            while (isActive) {
                refresh()
                delay(prefs.intervalMin * 60_000L)
            }
        }
    }

    private suspend fun refresh() {
        val city = prefs.city
        try {
            val w = withContext(io) { source.fetch(city) }
            DebugLog.i("Weather", "${city.name}: ${w.now.tempC} °C, влажность ${w.now.humidity} %, код ${w.now.code}, осадки недавно ${w.now.wetLately}")
            _state.update { it.copy(weather = w, error = null).withGlass() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            DebugLog.w("Weather", "${city.name}: ${e.message}")
            _state.update { it.copy(error = e.userText(UiText.res(R.string.error_generic))) }
        }
    }

    fun setEnabled(on: Boolean) {
        prefs.enabled = on
        _state.update { (if (on) it else it.copy(weather = null)).copy(enabled = on).withGlass() }
        restart()
    }

    fun pickCity(c: City) {
        prefs.city = c
        _state.update { it.copy(city = c, results = emptyList(), weather = null).withGlass() }
        restart()
    }

    fun stepInterval(delta: Int) {
        val v = WeatherInterval.step(prefs.intervalMin, delta)
        prefs.intervalMin = v
        _state.update { it.copy(intervalMin = v) }
        restart()
    }

    /** City search as the user types (from two letters, half a second after the last one). */
    fun search(text: String) {
        searchJob?.cancel()
        if (text.trim().length < 2) { _state.update { it.copy(results = emptyList(), searching = false) }; return }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DELAY_MS)
            _state.update { it.copy(searching = true) }
            val found = try { withContext(io) { source.search(text) } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { emptyList() }
            _state.update { it.copy(results = found, searching = false) }
        }
    }

    /** The hidden test: a hand-set weather for the glass; null = the real weather again. */
    fun setTest(t: TestWeather?) {
        prefs.test = t
        _state.update { it.copy(test = t).withGlass() }
    }

    /** Stops fetching (tests; the app lets the view model end with the activity). */
    fun stop() { loop?.cancel(); searchJob?.cancel() }

    companion object {
        private const val SEARCH_DELAY_MS = 500L

        fun factory(container: AppContainer, context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer { WeatherViewModel(OpenMeteoSource(container.http), SharedWeatherPrefs(context)) }
        }
    }
}
