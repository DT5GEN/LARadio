package app.smradio.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.smradio.data.ScanState
import app.smradio.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The disturbances of the CRT look have their own switches; the way to the countries on the home screen can be hidden. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w360dp-h800dp")
class SettingsCrtTest {
    @get:Rule val compose = createComposeRule()
    private var settings by mutableStateOf(Settings())

    private fun show(level: Int) {
        settings = Settings(crt = level)
        compose.setContent {
            SettingsScreen(
                settings = settings, sleepEnd = null, onQuality = {}, onBuffer = {}, onSleep = {}, onCrt = { settings = settings.copy(crt = it) }, onRecMode = {}, scan = ScanState(),
                onHealthScan = {}, onHideDead = {}, onScanNow = {}, onStopScan = {}, onDebug = {}, onOpenLog = {}, onShareLog = {}, onCountries = {}, onAdmin = {}, onBack = {},
                onCrtBand = { settings = settings.copy(crtBand = it) }, onCrtJumps = { settings = settings.copy(crtJumps = it) },
                onCountriesButton = { settings = settings.copy(countriesButton = it) },
            )
        }
    }

    private fun tap(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()

    @Test fun `in hardcore both are switched, each by itself`() {
        show(3)
        compose.onNodeWithText("БЕГУЩАЯ ПОЛОСА").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("ПРЫЖКИ КАДРА").performScrollTo().assertIsDisplayed()
        tap("crt-band-off")
        assertEquals(false to null, settings.crtBand to settings.crtJumps)
        tap("crt-jumps-off")
        assertEquals(false to false, settings.crtBand to settings.crtJumps)
        tap("crt-band-on")
        assertEquals(true to false, settings.crtBand to settings.crtJumps)
    }

    @Test fun `the jumps are offered only where they are`() {
        show(2)
        compose.onNodeWithText("БЕГУЩАЯ ПОЛОСА").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("ПРЫЖКИ КАДРА").assertDoesNotExist()
        compose.runOnIdle { settings = settings.copy(crt = 1) }
        compose.onNodeWithText("БЕГУЩАЯ ПОЛОСА").assertDoesNotExist()
    }

    @Test fun `without a choice they are as the animations of the system`() {
        for (on in listOf(true, false)) {
            assertEquals(on, CrtFx.on(null, animations = on))
            assertTrue(CrtFx.on(true, animations = on))
            assertFalse(CrtFx.on(false, animations = on))
        }
    }

    @Test fun `the way to the countries is hidden and shown`() {
        show(2)
        assertTrue(settings.countriesButton)
        compose.onNodeWithText("СКРЫТЬ").performScrollTo().performClick()
        assertFalse(settings.countriesButton)
        compose.onNodeWithText("ПОКАЗЫВАТЬ").performScrollTo().performClick()
        assertTrue(settings.countriesButton)
    }
}
