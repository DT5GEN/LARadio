package app.smradio.weather

import androidx.core.content.edit
import android.content.Context

/** [WeatherPrefs] in the app's SharedPreferences ("weather"). */
class SharedWeatherPrefs(context: Context) : WeatherPrefs {
    private val p = context.applicationContext.getSharedPreferences("weather", Context.MODE_PRIVATE)

    override var enabled: Boolean
        get() = p.getBoolean("enabled", false)
        set(v) { p.edit { putBoolean("enabled", v) } }

    override var city: City
        get() = if (!p.contains("lat")) WeatherPrefs.DEFAULT_CITY else City(
            p.getString("name", null).orEmpty(), p.getString("country", null).orEmpty(),
            p.getFloat("lat", 0f).toDouble(), p.getFloat("lon", 0f).toDouble(),
        )
        set(c) { p.edit { putString("name", c.name).putString("country", c.country).putFloat("lat", c.lat.toFloat()).putFloat("lon", c.lon.toFloat()) } }

    override var intervalMin: Int
        get() = p.getInt("interval", WeatherInterval.DEFAULT_MIN)
        set(v) { p.edit { putInt("interval", v) } }

    override var glass: Boolean
        get() = p.getBoolean("glass", false)
        set(v) { p.edit { putBoolean("glass", v) } }

    override var glassFull: Boolean
        get() = p.getBoolean("glassFull", false)
        set(v) { p.edit { putBoolean("glassFull", v) } }

    override var frostStyle: FrostStyle
        get() = runCatching { FrostStyle.valueOf(p.getString("frostStyle", null) ?: "AUTO") }.getOrDefault(FrostStyle.AUTO)
        set(v) { p.edit { putString("frostStyle", v.name) } }

    override var test: TestWeather?
        get() = if (!p.getBoolean("test", false)) null
            else TestWeather(p.getFloat("testTemp", -10f).toDouble(), p.getInt("testHum", 90), p.getBoolean("testFog", false),
                TestFall.entries.firstOrNull { it.name == p.getString("testFall", null) } ?: TestFall.NONE)
        set(t) {
            p.edit {
                putBoolean("test", t != null)
                if (t != null) putFloat("testTemp", t.tempC.toFloat()).putInt("testHum", t.humidity).putBoolean("testFog", t.fog).putString("testFall", t.fall.name)
            }
        }
}
