package app.smradio.weather

import android.content.Context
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
    /** the look of the frost (hidden weather test) */
    var frostStyle: FrostStyle

    companion object {
        val DEFAULT_CITY = City("Бишкек", "Киргизия", 42.87, 74.59)
    }
}

class SharedWeatherPrefs(context: Context) : WeatherPrefs {
    private val p = context.applicationContext.getSharedPreferences("weather", Context.MODE_PRIVATE)

    override var enabled: Boolean
        get() = p.getBoolean("enabled", false)
        set(v) { p.edit().putBoolean("enabled", v).apply() }

    override var city: City
        get() = if (!p.contains("lat")) WeatherPrefs.DEFAULT_CITY else City(
            p.getString("name", null).orEmpty(), p.getString("country", null).orEmpty(),
            p.getFloat("lat", 0f).toDouble(), p.getFloat("lon", 0f).toDouble(),
        )
        set(c) { p.edit().putString("name", c.name).putString("country", c.country).putFloat("lat", c.lat.toFloat()).putFloat("lon", c.lon.toFloat()).apply() }

    override var intervalMin: Int
        get() = p.getInt("interval", WeatherInterval.DEFAULT_MIN)
        set(v) { p.edit().putInt("interval", v).apply() }

    override var glass: Boolean
        get() = p.getBoolean("glass", true)
        set(v) { p.edit().putBoolean("glass", v).apply() }

    override var frostStyle: FrostStyle
        get() = runCatching { FrostStyle.valueOf(p.getString("frostStyle", null) ?: "AUTO") }.getOrDefault(FrostStyle.AUTO)
        set(v) { p.edit().putString("frostStyle", v.name).apply() }

    override var test: TestWeather?
        get() = if (!p.getBoolean("test", false)) null
            else TestWeather(p.getFloat("testTemp", -10f).toDouble(), p.getInt("testHum", 90), p.getBoolean("testFog", false))
        set(t) {
            val e = p.edit().putBoolean("test", t != null)
            if (t != null) e.putFloat("testTemp", t.tempC.toFloat()).putInt("testHum", t.humidity).putBoolean("testFog", t.fog)
            e.apply()
        }
}
