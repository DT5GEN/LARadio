package app.smradio.copy

import app.smradio.alarm.Alarm
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.schedule.RecPlan
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class SettingsCopyTest {
    private val values = mapOf<String, Any>(
        "settings.favorites" to setOf("kcrw", "power106"), "settings.selected_regions" to "la,us,ru", "settings.crt_level" to 2, "settings.eq_gains" to "0.0,1.5,-3.0,0.0,2.0",
        "display.palette" to "AMBER", "display.liked_photos" to setOf("File:A.jpg"), "weather.lat" to 50.45f, "weather.enabled" to true, "language.chosen" to "",
    )
    private val copy = SettingsCopy(
        "0.8.0", 1_766_900_000_000, values,
        stations = listOf(Station("own-1", "Mine", streams = listOf(Stream("https://a.b/c")))),
        alarms = listOf(Alarm(hour = 6, minute = 45, days = setOf(1, 2), enabled = true, due = 5L), Alarm(id = "two", enabled = false)),
        plans = listOf(RecPlan("p", "kcrw", "KCRW", startMs = 1_766_900_000_000, durationMin = 60)),
        texts = JsonArray(listOf(JsonPrimitive("a text"))),
    )

    private fun read(text: String) = SettingsCopy.read(text) { true }
    private fun why(text: String) = (read(text) as SettingsCopy.Read.Bad).why

    @Test fun `the side of the buttons and the favourites of the world go with the rest`() =
        assertTrue(SettingsCopy.KEYS.map { it.id }.containsAll(listOf("display.buttons_left", "settings.favorites_world")))

    @Test fun `what is written is read again, all of it`() {
        assertEquals(SettingsCopy.Read.Good(copy), read(copy.encode()))
        assertEquals(2, copy.favorites)
        assertEquals(1, copy.photos)
        assertEquals("AMBER", copy[SettingsCopy.KEYS.first { it.id == "display.palette" }])
    }

    @Test fun `only what is on the list gets into the file`() {
        val text = copy.copy(values = values + mapOf("settings.api_key" to "sk-secret", "settings.last_station" to "kcrw", "settings.proxy" to "vless-secret")).encode()
        for (no in listOf("secret", "api_key", "last_station", "proxy")) assertFalse(no, no in text)
        for (k in SettingsCopy.KEYS) assertFalse(k.id, Regex("key|proxy|xray|token|password|secret", RegexOption.IGNORE_CASE).containsMatchIn(k.name))
        assertEquals("no key twice", SettingsCopy.KEYS.size, SettingsCopy.KEYS.map { it.id }.distinct().size)
    }

    @Test fun `a value of another kind does not get into the file`() {
        assertFalse("crt_level" in copy.copy(values = mapOf("settings.crt_level" to "2")).encode())
        assertFalse("nor one that would spoil the file", "crt_level" in copy.copy(values = mapOf("settings.crt_level" to 9)).encode())
    }

    @Test fun `somebody else's file`() {
        for (s in listOf("", "hello", "[1,2]", "{}", """{"app":"other","what":"settings","schema":1}""", """{"app":"app.smradio","what":"log","schema":1}""")) assertEquals(s, SettingsCopy.Wrong.ALIEN, why(s))
    }

    @Test fun `half a file and a spoiled one`() {
        val text = copy.encode()
        assertEquals(SettingsCopy.Wrong.DAMAGED, why(text.take(text.length / 2)))
        for ((from, to) in listOf(
            "\"settings.crt_level\": 2" to "\"settings.crt_level\": 9", "\"settings.crt_level\": 2" to "\"settings.crt_level\": \"2\"", "\"AMBER\"" to "7", "\"AMBER\"" to "\"no such, really\"",
            "\"la,us,ru\"" to "\"la,us,ru,de\"", "\"weather.enabled\": true" to "\"weather.enabled\": \"true\"", "50.45" to "5000", "\"hour\": 6" to "\"hour\": 26", "0.0,1.5" to "0.0,x",
            "\"durationMin\": 60" to "\"durationMin\": 0", "\"schema\": 1" to "\"schema\": \"one\"", "\"texts\"" to "\"txts\"", "\"date\": 1766900000000" to "\"date\": \"today\"", "\"two\"" to "\"alarm\"",
        )) {
            assertTrue(from, from in text)
            assertEquals("$from, $to", SettingsCopy.Wrong.DAMAGED, why(text.replace(from, to)))
        }
        assertEquals(SettingsCopy.Read.Bad(SettingsCopy.Wrong.DAMAGED), SettingsCopy.read(text) { false })
    }

    @Test fun `from a newer app, and too big`() {
        assertEquals(SettingsCopy.Wrong.NEWER, why(copy.encode().replace("\"schema\": 1", "\"schema\": 2")))
        assertEquals(SettingsCopy.Wrong.TOO_BIG, why(" ".repeat(SettingsCopy.MOST_BYTES + 1)))
    }

    @Test fun `something unknown is left alone`() {
        val text = copy.encode().replace("\"display.palette\"", "\"display.new_thing\": 1, \"display.palette\"")
        assertEquals(SettingsCopy.Read.Good(copy), read(text))
    }

    @Test fun `the alarms ring at their next time, not at the one of the copy`() {
        val utc = TimeZone.getTimeZone("UTC")
        // a Sunday, noon
        val now = 1_766_923_200_000L
        val (one, two) = copy.alarmsNow(now, utc)
        assertEquals(1_766_990_700_000, one.due)
        assertTrue(one.enabled)
        assertNull(two.due)
    }
}
