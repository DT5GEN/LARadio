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

/** What falls on the glass, each 0..1: drizzle is a weak rain, a downpour a full one; both at once is wet snow. */
data class Fall(val rain: Float, val snow: Float) {
    companion object {
        val NONE = Fall(0f, 0f)

        /** by the WMO code */
        fun of(code: Int): Fall = when (code) {
            51 -> Fall(0.12f, 0f)
            53 -> Fall(0.18f, 0f)
            55 -> Fall(0.25f, 0f)
            61, 80 -> Fall(0.42f, 0f)
            63, 81 -> Fall(0.6f, 0f)
            65 -> Fall(0.85f, 0f)
            82, 95, 96, 99 -> Fall(1f, 0f)
            71, 77 -> Fall(0f, 0.4f)
            85 -> Fall(0f, 0.55f)
            73 -> Fall(0f, 0.7f)
            75, 86 -> Fall(0f, 1f)
            56, 66 -> Fall(0.2f, 0.4f)
            57, 67 -> Fall(0.4f, 0.6f)
            else -> NONE
        }
    }
}

/** What falls in the weather set by hand; [code]: of the real weather that is like it. */
enum class TestFall(val code: Int) { NONE(3), DRIZZLE(53), RAIN(63), STORM(82), SNOW(73), SLEET(67) }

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
data class TestWeather(val tempC: Double, val humidity: Int, val fog: Boolean, val fall: TestFall = TestFall.NONE)

/**
 * How much of the glass is frozen and how much misted, 0..1. Frost starts at 0 °C (a little) and covers the whole
 * glass at −10 °C; fog comes from a foggy sky, damp air (85 %+) or rain lately, and never where the glass is frozen.
 * While something falls ([fall]) there is no fog: the drops lie on a clear glass.
 */
data class Glass(val frost: Float, val fog: Float, val fall: Fall = Fall.NONE) {
    companion object {
        val CLEAR = Glass(0f, 0f)

        fun of(tempC: Double, humidity: Int, sky: Sky, wetLately: Boolean, fall: Fall = Fall.NONE): Glass {
            val frost = if (tempC > 0) 0f else (0.15f + (-tempC).toFloat() / 10f * 0.85f).coerceIn(0f, 1f)
            val damp = if (humidity >= 85) (humidity - 85) / 15f * 0.8f else 0f
            val fog = maxOf(if (sky == Sky.FOG) 0.8f else 0f, damp, if (wetLately) 0.35f else 0f).coerceIn(0f, 1f)
            return Glass(frost, if (fall != Fall.NONE) 0f else fog * (1f - frost), fall)
        }

        fun of(now: WeatherNow) = of(now.tempC, now.humidity, now.sky, now.wetLately, Fall.of(now.code))
        fun of(t: TestWeather) = of(t.tempC, t.humidity, if (t.fog) Sky.FOG else Sky.CLOUDY, false, Fall.of(t.fall.code))
    }
}

/** How often the weather is fetched: ±5 minutes on the settings screen, 5..60. */
object WeatherInterval {
    const val DEFAULT_MIN = 15
    const val MIN = 5
    const val MAX = 60
    fun step(current: Int, delta: Int) = (current + delta).coerceIn(MIN, MAX)
}
