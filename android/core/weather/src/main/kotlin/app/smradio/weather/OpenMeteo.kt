package app.smradio.weather

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.net.URLEncoder
import java.util.Locale

/**
 * Open-Meteo (open-meteo.com): free, no key, one request gives the current weather, the hours and a week. The
 * answers are read here without the network (unit-tested).
 */
object OpenMeteo {
    private val json = Json { ignoreUnknownKeys = true }
    private val PARTS = listOf("03:00", "09:00", "15:00", "21:00")

    fun forecastUrl(c: City): String = "https://api.open-meteo.com/v1/forecast?latitude=${f(c.lat)}&longitude=${f(c.lon)}" +
        "&current=temperature_2m,relative_humidity_2m,weather_code,is_day,precipitation" +
        "&hourly=temperature_2m,weather_code,precipitation,precipitation_probability" +
        "&past_hours=3&forecast_days=7&timezone=auto"

    fun searchUrl(name: String, language: String): String =
        "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(name.trim(), "UTF-8")}&count=8&language=$language&format=json"

    private fun f(d: Double) = String.format(Locale.US, "%.2f", d)

    fun parseForecast(body: String, timeMs: Long): Weather {
        val root = json.parseToJsonElement(body) as JsonObject
        val cur = root["current"] as JsonObject
        val nowTime = cur.str("time").orEmpty()
        val hourly = root["hourly"] as? JsonObject
        val times = hourly?.arr("time")?.map { (it as JsonPrimitive).content }.orEmpty()
        val temps = hourly?.arr("temperature_2m")?.map { (it as? JsonPrimitive)?.doubleOrNull }.orEmpty()
        val codes = hourly?.arr("weather_code")?.map { (it as? JsonPrimitive)?.intOrNull }.orEmpty()
        val precip = hourly?.arr("precipitation")?.map { (it as? JsonPrimitive)?.doubleOrNull ?: 0.0 }.orEmpty()
        val chance = hourly?.arr("precipitation_probability")?.map { (it as? JsonPrimitive)?.intOrNull ?: 0 }.orEmpty()
        // the hours before now in the answer are the last three (past_hours=3)
        val wet = (cur.num("precipitation") ?: 0.0) > 0.1 ||
            times.indices.any { times[it] <= nowTime && precip.getOrElse(it) { 0.0 } > 0.1 }
        val now = WeatherNow(
            tempC = cur.num("temperature_2m") ?: 0.0,
            humidity = cur.num("relative_humidity_2m")?.toInt() ?: 0,
            code = cur.num("weather_code")?.toInt() ?: 3,
            isDay = (cur.num("is_day") ?: 1.0) > 0.5,
            wetLately = wet,
        )
        val days = times.indices.groupBy { times[it].substringBefore('T') }.map { (date, idx) ->
            WeatherDay(date, PARTS.map { hm ->
                idx.firstOrNull { times[it].substringAfter('T') == hm }?.let { i ->
                    val t = temps.getOrNull(i); val c = codes.getOrNull(i)
                    if (t == null || c == null) null else DayPart(t, c, chance.getOrElse(i) { 0 })
                }
            })
        }.filter { d -> d.parts.any { it != null } }
        return Weather(now, days, timeMs)
    }

    fun parseCities(body: String): List<City> {
        val root = json.parseToJsonElement(body) as? JsonObject ?: return emptyList()
        return root.arr("results")?.mapNotNull { r ->
            val o = r as? JsonObject ?: return@mapNotNull null
            val lat = o.num("latitude") ?: return@mapNotNull null
            val lon = o.num("longitude") ?: return@mapNotNull null
            City(o.str("name").orEmpty(), o.str("country").orEmpty(), lat, lon)
        }.orEmpty()
    }

    private fun JsonObject.arr(k: String) = this[k] as? JsonArray
    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.num(k: String) = (this[k] as? JsonPrimitive)?.doubleOrNull
}
