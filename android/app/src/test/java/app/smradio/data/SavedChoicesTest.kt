package app.smradio.data

import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import app.smradio.display.DisplayPrefs
import app.smradio.playback.OtherAudio
import app.smradio.playback.SharedOtherAudio
import app.smradio.skins.HeaderSkin
import app.smradio.weather.SharedWeatherPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Defaults changed between versions: a choice made earlier stays, whoever has not chosen gets the new default. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SavedChoicesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun file(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    @Test fun `a new installation has no glass effects, another app pauses the radio`() {
        assertFalse(SharedWeatherPrefs(context).glass)
        assertFalse("the glass over the whole screen", SharedWeatherPrefs(context).glassFull)
        assertEquals(OtherAudio.Mode.PAUSE, SharedOtherAudio(context).mode)
        assertTrue("goes on after YouTube", SharedOtherAudio(context).afterMusic)
    }

    @Test fun `after an update without a choice the glass is off, the weather itself stays`() {
        file("weather").edit { putBoolean("enabled", true).putInt("interval", 30).putString("frostStyle", "MATTE") }
        val prefs = SharedWeatherPrefs(context)
        assertFalse(prefs.glass)
        assertTrue(prefs.enabled)
        assertEquals(30, prefs.intervalMin)
        assertEquals(OtherAudio.Mode.PAUSE, SharedOtherAudio(context).mode)
    }

    @Test fun `after an update the choices made earlier stay`() {
        for (on in listOf(true, false)) {
            file("weather").edit { putBoolean("glass", on) }
            assertEquals(on, SharedWeatherPrefs(context).glass)
        }
        for (m in OtherAudio.Mode.entries) {
            file("audio").edit { putString("other", m.name) }
            assertEquals(m, SharedOtherAudio(context).mode)
        }
    }

    @Test fun `the header shows the collage until another look is chosen`() {
        assertEquals(HeaderSkin.COLLAGE, DisplayPrefs(context).headerSkin)
        for (skin in HeaderSkin.entries) {
            file("display").edit { putString("header_skin", skin.name) }
            assertEquals(skin, DisplayPrefs(context).headerSkin)
        }
    }

    @Test fun `a new choice is kept`() {
        SharedWeatherPrefs(context).glass = true
        SharedOtherAudio(context).mode = OtherAudio.Mode.OFF
        assertTrue(SharedWeatherPrefs(context).glass)
        assertEquals(OtherAudio.Mode.OFF, SharedOtherAudio(context).mode)
        SharedOtherAudio(context).afterMusic = false
        assertFalse(SharedOtherAudio(context).afterMusic)
    }
}
