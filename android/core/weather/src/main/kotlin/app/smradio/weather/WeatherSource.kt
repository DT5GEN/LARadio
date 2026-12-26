package app.smradio.weather

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** Where the weather comes from (Open-Meteo in the app, a fake in tests). */
interface WeatherSource {
    suspend fun fetch(city: City): Weather
    suspend fun search(name: String): List<City>
}

class OpenMeteoSource(private val http: OkHttpClient) : WeatherSource {
    override suspend fun fetch(city: City): Weather = withContext(Dispatchers.IO) {
        OpenMeteo.parseForecast(get(OpenMeteo.forecastUrl(city)), System.currentTimeMillis())
    }

    override suspend fun search(name: String): List<City> = withContext(Dispatchers.IO) {
        OpenMeteo.parseCities(get(OpenMeteo.searchUrl(name, java.util.Locale.getDefault().language.ifBlank { "ru" })))
    }

    private fun get(url: String): String = http.newCall(Request.Builder().url(url).build()).execute().use { r ->
        if (!r.isSuccessful) throw IOException("Open-Meteo HTTP ${r.code}")
        r.body?.string() ?: throw IOException("Open-Meteo: empty answer")
    }
}

/** The weather settings: on or off, the city, how often to fetch, and the hand-set test weather (hidden menu). */
interface WeatherPrefs {
    var enabled: Boolean
    var city: City
    var intervalMin: Int
    var test: TestWeather?
    /** the frost and fog layer over the interface (the weather in the corner stays) */
    var glass: Boolean
    /** that layer over the whole screen, wiped and breathed on; otherwise only the light one ([LightGlass]) */
    var glassFull: Boolean
    /** the look of the frost (hidden weather test) */
    var frostStyle: FrostStyle

    companion object {
        val DEFAULT_CITY = City("Бишкек", "Киргизия", 42.87, 74.59)
    }
}
