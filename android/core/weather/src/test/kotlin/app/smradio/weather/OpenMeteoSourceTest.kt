package app.smradio.weather

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

/** The Open-Meteo client with the network replaced by canned answers. */
class OpenMeteoSourceTest {
    private val asked = mutableListOf<String>()
    private var code = 200
    private var body = ""
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        asked += request.url.toString()
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("HTTP $code")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()
    private val source = OpenMeteoSource(http) { "ru" }
    private val bishkek = City("Бишкек", "Киргизия", 42.87, 74.59)

    @Test fun `the weather of the city is fetched from its forecast address`() {
        body = """{"current":{"time":"2026-12-02T16:30","temperature_2m":-4.6,"relative_humidity_2m":81,"weather_code":71,"is_day":1,"precipitation":0.0}}"""
        val weather = runBlocking { source.fetch(bishkek) }
        assertEquals(OpenMeteo.forecastUrl(bishkek), asked.single())
        assertEquals(-4.6, weather.now.tempC, 0.001)
        assertEquals(Sky.SNOW, weather.now.sky)
    }

    @Test fun `a city is searched by its trimmed name`() {
        body = """{"results":[{"name":"Бишкек","latitude":42.87,"longitude":74.59,"country":"Киргизия"}]}"""
        assertEquals(listOf(bishkek), runBlocking { source.search(" Бишкек ") })
        assertTrue(asked.single().startsWith("https://geocoding-api.open-meteo.com/v1/search?name=%D0%91"))
    }

    @Test fun `a server error is an error, not empty weather`() {
        code = 502
        try {
            runBlocking { source.fetch(bishkek) }
            fail("an error was expected")
        } catch (e: IOException) {
            assertEquals("Open-Meteo HTTP 502", e.message)
        }
    }
}
