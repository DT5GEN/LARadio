package app.smradio.weather

/** The few pictures of an electronic clock's weather display. */
enum class Sky { CLEAR, PARTLY, CLOUDY, FOG, DRIZZLE, RAIN, SLEET, SNOW, STORM }

/** WMO weather codes (what Open-Meteo sends) to a [Sky]. */
object WeatherCodes {
    fun sky(code: Int): Sky = when (code) {
        0 -> Sky.CLEAR
        1, 2 -> Sky.PARTLY
        3 -> Sky.CLOUDY
        45, 48 -> Sky.FOG
        51, 53, 55 -> Sky.DRIZZLE
        56, 57, 66, 67 -> Sky.SLEET
        61, 63, 65, 80, 81, 82 -> Sky.RAIN
        71, 73, 75, 77, 85, 86 -> Sky.SNOW
        95, 96, 99 -> Sky.STORM
        else -> Sky.CLOUDY
    }
}

data class City(val name: String, val country: String, val lat: Double, val lon: Double)

/** [wetLately]: rain or snow in the last hours (a wet street mists the glass). */
data class WeatherNow(val tempC: Double, val humidity: Int, val code: Int, val isDay: Boolean, val wetLately: Boolean) {
    val sky: Sky get() = WeatherCodes.sky(code)
}

data class DayPart(val tempC: Double, val code: Int, val rainChance: Int)

/** A day of the forecast: [parts] = night (3:00), morning (9:00), day (15:00), evening (21:00); null = already past. */
data class WeatherDay(val date: String, val parts: List<DayPart?>)

data class Weather(val now: WeatherNow, val days: List<WeatherDay>, val timeMs: Long)

/** Weather set by hand in the hidden menu, to see the glass without waiting for frost. */
data class TestWeather(val tempC: Double, val humidity: Int, val fog: Boolean)

/**
 * How much of the glass is frozen and how much misted, 0..1. Frost starts at 0 °C (a little) and covers the whole
 * glass at −10 °C; fog comes from a foggy sky, damp air (85 %+) or rain lately, and never where the glass is frozen.
 */
data class Glass(val frost: Float, val fog: Float) {
    companion object {
        val CLEAR = Glass(0f, 0f)

        fun of(tempC: Double, humidity: Int, sky: Sky, wetLately: Boolean): Glass {
            val frost = if (tempC > 0) 0f else (0.15f + (-tempC).toFloat() / 10f * 0.85f).coerceIn(0f, 1f)
            val damp = if (humidity >= 85) (humidity - 85) / 15f * 0.8f else 0f
            val fog = maxOf(if (sky == Sky.FOG) 0.8f else 0f, damp, if (wetLately) 0.35f else 0f).coerceIn(0f, 1f)
            return Glass(frost, fog * (1f - frost))
        }

        fun of(now: WeatherNow) = of(now.tempC, now.humidity, now.sky, now.wetLately)
        fun of(t: TestWeather) = of(t.tempC, t.humidity, if (t.fog) Sky.FOG else Sky.CLOUDY, false)
    }
}

/** How often the weather is fetched: ±5 minutes on the settings screen, 5..60. */
object WeatherInterval {
    const val DEFAULT_MIN = 15
    const val MIN = 5
    const val MAX = 60
    fun step(current: Int, delta: Int) = (current + delta).coerceIn(MIN, MAX)
}
