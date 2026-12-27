package app.smradio.data

import androidx.test.core.app.ApplicationProvider
import app.smradio.playback.LastStation
import app.smradio.playback.dsp.EqState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The settings on disk (DataStore). One test: the DataStore of a name is one per process, and Robolectric gives each
 * test a fresh folder, so a second test would write into the first one's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PrefsTest {
    private val prefs = Prefs(ApplicationProvider.getApplicationContext())

    @Test fun `the settings keep what was saved and start from the defaults`() = runBlocking {
        assertEquals(Settings(), prefs.settings.first().copy())
        assertEquals("a new installation records whole songs", 2, prefs.settings.first().recMode)
        // every setting is written at once, so a zero of an older version was not a choice
        prefs.saveAsBefore070(recMode = 0)
        assertEquals("one track of an older version", 2, prefs.settings.first().recMode)
        prefs.saveAsBefore070(recMode = 1)
        assertEquals("the air was a choice", 1, prefs.settings.first().recMode)
        prefs.saveAsBefore070(recMode = 0)
        prefs.saveSettings(prefs.settings.first().copy(crt = 1))
        assertEquals("another setting was changed", 2, prefs.settings.first().recMode)
        prefs.saveSettings(prefs.settings.first().copy(recMode = 0))
        assertEquals("one track chosen after the update stays", 0, prefs.settings.first().recMode)
        prefs.saveSettings(prefs.settings.first().copy(crt = 2))
        assertEquals("and is not changed again", 0, prefs.settings.first().recMode)

        assertEquals("in Russian", listOf("ru", "es", "la"), prefs.selectedRegions.first())
        assertEquals("the first tab is open", "ru", prefs.region.first())
        assertEquals(EqState(), prefs.eq.first())

        val s = Settings(quality = QualitySetting.values().last(), buffer = BufferProfile.values().last(), crt = 0, crtBand = false, crtJumps = true, countriesButton = false, recMode = 1, debug = true, healthScan = false, hideDead = false, bigLyrics = false)
        prefs.saveSettings(s)
        assertEquals(s, prefs.settings.first())

        prefs.saveSelectedRegions(listOf("ua", "ru", "la", "es"))
        assertEquals("only three tabs", listOf("ua", "ru", "la"), prefs.selectedRegions.first())
        assertEquals("no tab was opened by hand yet", "ua", prefs.region.first())
        prefs.saveRegion("la")
        assertEquals("la", prefs.region.first())

        prefs.toggleFavorite("a")
        prefs.toggleFavorite("b")
        prefs.toggleFavorite("a")
        assertEquals(setOf("b"), prefs.favorites.first())

        val eq = EqState(enabled = false, gains = List(EqState().gains.size) { it.toFloat() })
        prefs.saveEq(eq)
        assertEquals(eq, prefs.eq.first())

        val radio = LastStation("s1", listOf("s1", "s2"))
        prefs.saveLastStation(radio)
        assertEquals(radio, prefs.lastPlayed.first())
        val rec = LastStation("rec:r1", listOf("rec:r1"), positionMs = 42_000)
        prefs.saveLastRecording(rec)
        assertEquals("a recording played last", rec, prefs.lastPlayed.first())
        assertEquals("the station is still remembered", radio, prefs.lastStation.first())
        prefs.saveLastSourceRadio()
        assertEquals(radio, prefs.lastPlayed.first())
    }
}
