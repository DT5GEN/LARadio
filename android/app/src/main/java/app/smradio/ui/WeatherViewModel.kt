package app.smradio.ui

import app.smradio.text.Language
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
    val glassOn: Boolean = false,
    /** the glass over the whole screen instead of the light one */
    val glassFull: Boolean = false,
    val frostStyle: app.smradio.weather.FrostStyle = app.smradio.weather.FrostStyle.AUTO,
    /** the "wipe the glass" mode: touches go to the glass, not to the app */
    val wiping: Boolean = false,
) {
    /** what the corner shows: the test weather while it is on, else the real one */
    val shown: app.smradio.weather.WeatherNow?
        get() = test?.let { app.smradio.weather.WeatherNow(it.tempC, it.humidity, if (it.fall != app.smradio.weather.TestFall.NONE) it.fall.code else if (it.fog) 45 else if (it.tempC <= 0) 71 else 3, true, false) }
            ?: weather?.now

    /** what the glass layer draws: nothing when switched off (a test always shows) */
    val shownGlass: Glass get() = if (glassShown) glass else Glass.CLEAR

    /** the "glass" mode (wipe it, breathe on it) can open, even on a clear glass; the light glass needs none */
    val canWipe: Boolean get() = glassShown && glassFull

    /** the glass layer is on */
    val glassShown: Boolean get() = enabled && glassOn || test != null
}

/**
 * The weather: shown in the bottom right corner (tap and hold: the week ahead) and used by the "weather glass".
 * Fetched at once and then every [WeatherPrefs.intervalMin] minutes while switched on.
 */
class WeatherViewModel(
    private val source: WeatherSource,
    private val prefs: WeatherPrefs,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _state = MutableStateFlow(WeatherUi(prefs.enabled, prefs.city, prefs.intervalMin, test = prefs.test, glassOn = prefs.glass, glassFull = prefs.glassFull, frostStyle = prefs.frostStyle).withGlass())
    val state: StateFlow<WeatherUi> = _state.asStateFlow()

    /** the water on the glass lives as long as this: longer than the screen, which a turn of the phone makes anew */
    val glass = GlassKeeper()

    private var loop: Job? = null
    private var searchJob: Job? = null

    init { restart() }

    private fun WeatherUi.withGlass() = copy(glass = test?.let { Glass.of(it) } ?: weather?.now?.let { Glass.of(it) } ?: Glass.CLEAR).endWipeIfClear()

    private fun WeatherUi.endWipeIfClear() = if (wiping && !canWipe) copy(wiping = false) else this

    /** [fetchNow] false: a new interval only changes the pace (tapping ±5 must not fire a request per tap) */
    private fun restart(fetchNow: Boolean = true) {
        loop?.cancel()
        if (!prefs.enabled) return
        loop = viewModelScope.launch {
            if (!fetchNow) delay(prefs.intervalMin * 60_000L)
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
        restart(fetchNow = false)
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

    fun setFrostStyle(s: app.smradio.weather.FrostStyle) {
        prefs.frostStyle = s
        _state.update { it.copy(frostStyle = s) }
    }

    fun setGlass(on: Boolean) {
        prefs.glass = on
        _state.update { it.copy(glassOn = on).endWipeIfClear() }
    }

    fun setGlassFull(on: Boolean) {
        prefs.glassFull = on
        _state.update { it.copy(glassFull = on).endWipeIfClear() }
        DebugLog.i("Weather", "стекло на весь экран: $on")
    }

    /** A tap on the weather corner: open or close the "glass" mode — wipe the frost or fog, breathe on the glass. */
    fun toggleWiping() = _state.update { if (it.wiping) it.copy(wiping = false) else it.copy(wiping = it.canWipe) }

    fun stopWiping() = _state.update { it.copy(wiping = false) }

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
            initializer { WeatherViewModel(OpenMeteoSource(container.network.http) { Language.of(context).tag }, SharedWeatherPrefs(context)) }
        }
    }
}
