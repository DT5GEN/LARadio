package app.smradio.text

import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import app.smradio.R
import app.smradio.ui.AllCountries
import app.smradio.data.DEFAULT_GENRES
import app.smradio.playback.StationSearch
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.ui.PrefsLanguage
import app.smradio.weather.SharedWeatherPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Which language the app speaks: chosen, of the phone, kept for who had the app before. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "es")
class LanguageTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val system get() = app.getSystemService(LocaleManager::class.java)
    private val choice get() = LanguageChoice(app)
    private fun usedBefore() { File(app.filesDir, "logs").mkdirs() }

    @Test fun `a new installation speaks as the phone does`() {
        choice.start(unlocked = true)
        assertNull(choice.chosen)
        assertTrue(system.applicationLocales.isEmpty)
        assertEquals(Language.ES, Language.first(app))
    }

    @Test fun `who had the app keeps Russian, whatever the phone speaks`() {
        usedBefore()
        choice.start(unlocked = true)
        assertEquals(Language.RU, choice.chosen)
        assertEquals("ru", system.applicationLocales.toLanguageTags())
        assertEquals(Language.RU, Language.first(app))
    }

    @Test fun `it is asked once, a start later changes nothing`() {
        choice.start(unlocked = true)
        usedBefore()
        choice.start(unlocked = true)
        assertNull(choice.chosen)
    }

    @Test fun `a phone still locked decides nothing`() {
        choice.start(unlocked = false)
        usedBefore()
        choice.start(unlocked = true)
        assertEquals(Language.RU, choice.chosen)
    }

    @Test fun `the choice made in the settings of the phone is the choice`() {
        choice.start(unlocked = true)
        system.applicationLocales = LocaleList.forLanguageTags("uk")
        choice.start(unlocked = true)
        assertEquals(Language.UK, choice.chosen)
        system.applicationLocales = LocaleList.getEmptyLocaleList()
        assertNull(choice.chosen)
    }

    @Test fun `a phone restored from a backup gets the choice back`() {
        choice.start(unlocked = true)
        choice.choose(Language.EN)
        app.createDeviceProtectedStorageContext().getSharedPreferences(LanguageChoice.STORE, Context.MODE_PRIVATE).edit().putLong("install", 1L).commit()
        system.applicationLocales = LocaleList.getEmptyLocaleList()
        choice.start(unlocked = true)
        assertEquals(Language.EN, choice.chosen)
    }

    @Config(sdk = [32]) @Test fun `an older phone is told by the app itself`() {
        choice.start(unlocked = true)
        choice.choose(Language.EN)
        assertEquals("Settings", app.getString(R.string.settings_title))
        assertEquals("the notification and the car follow", Language.EN, Language.now.value)
        assertEquals("Settings", LanguageChoice.wrap(app).getString(R.string.settings_title))
        choice.choose(Language.RU)
        assertEquals("Настройки", app.getString(R.string.settings_title))
        assertEquals(Language.RU, LanguageChoice(app).chosen)
    }

    @Test @Config(qualifiers = "fr") fun `a language the app does not know is English`() = assertEquals(Language.EN, Language.of(app))

    @Test fun `the first countries and the city are of the first language and do not change with a later one`() {
        choice.start(unlocked = true)
        choice.choose(Language.EN)
        assertEquals(listOf("es", "mx", "la"), Language.first(app).firstCountries)
        assertEquals("Madrid", SharedWeatherPrefs(app).city.name)
    }

    @Test fun `who had the app has the countries and the city of before`() {
        usedBefore()
        choice.start(unlocked = true)
        assertEquals(listOf("ru", "es", "la"), Language.first(app).firstCountries)
        assertEquals("Бишкек", SharedWeatherPrefs(app).city.name)
    }

    @Test @Config(qualifiers = "ru") fun `lyrics are translated into the language of the interface until another is chosen`() {
        assertEquals("ru", PrefsLanguage(app).get())
        PrefsLanguage(app).set("de")
        assertEquals("de", PrefsLanguage(app).get())
    }

    @Test @Config(qualifiers = "en") fun `in English the lyrics are translated into English`() = assertEquals("en", PrefsLanguage(app).get())

    @Test @Config(qualifiers = "ru") fun `countries are called as before in Russian, in the order of the alphabet`() {
        val all = AllCountries.of(app).entries
        assertEquals("la", all.first().id)
        assertEquals("Лос-Анджелес", all.first().name)
        assertEquals("Австралия", all[1].name)
        assertEquals("США (вся страна)", all.first { it.id == "us" }.name)
        assertEquals("ЮАР", all.first { it.id == "za" }.name)
        assertEquals(all.drop(1).map { it.name }.sortedWith(java.text.Collator.getInstance(Language.RU.locale)), all.drop(1).map { it.name })
    }

    @Test fun `a country is found by its name in the interface, in Russian and in English`() {
        val all = AllCountries.of(app)
        assertEquals("Alemania", all.entries.first { it.id == "de" }.name)
        for (q in listOf("alem", "герм", "germ")) assertEquals(q, listOf("de"), all.find(q).map { it.id })
        assertEquals(listOf("fr"), all.find(" франц").map { it.id })
        assertEquals("all", all.entries, all.find(""))
        assertTrue(all.entries.size > 50 && all.entries.first().id == "la")
        assertTrue(all.find("ъъъ").isEmpty())
    }

    @Test @Config(qualifiers = "en") fun `every genre has its name`() {
        for (g in DEFAULT_GENRES) assertTrue(g.id, app.genreName(g).isNotBlank())
        assertEquals("Old school", app.genreName(DEFAULT_GENRES.first { it.id == "classic-hiphop" }))
    }

    @Test @Config(qualifiers = "en") fun `a request by voice is understood in every language`() {
        val words = SearchWords.of(app)
        fun station(id: String, genre: String) = Station(id, id.uppercase(), genres = listOf(genre), streams = listOf(Stream("http://x")))
        val all = listOf(station("aaa", "news"), station("bbb", "rock"))
        for (q in listOf("включи рок", "play rock", "включи радио новости")) assertEquals(q, if ("нов" in q) "aaa" else "bbb", StationSearch.best(q, all, words)?.id)
    }
}
