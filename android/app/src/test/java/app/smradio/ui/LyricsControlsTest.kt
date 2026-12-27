package app.smradio.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The controls under the lyrics (D-146): the language menu shows short names on the button and full ones in the list. */
@RunWith(RobolectricTestRunner::class)
// a phone-sized screen: on the small default one the presets lie below the edge (D-146)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w411dp-h891dp")
class LyricsControlsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `the language button opens the list and a choice reaches the caller`() {
        var picked: String? = null
        compose.setContent { LanguageChip(language = "ru", onLanguage = { picked = it }) }
        compose.onNodeWithText("РУС ▾").performClick()
        compose.onNodeWithText("English").performClick()
        assertEquals("en", picked)
    }

    @Test fun `choosing the language already set changes nothing`() {
        var picked: String? = null
        compose.setContent { LanguageChip(language = "ru", onLanguage = { picked = it }) }
        compose.onNodeWithText("РУС ▾").performClick()
        compose.onNodeWithText("Русский").performClick()
        assertNull(picked)
    }

    @Test fun `a control chip runs its action`() {
        var taps = 0
        compose.setContent { ControlChip("⧉ КОПИЯ") { taps++ } }
        compose.onNodeWithText("⧉ КОПИЯ").performClick()
        assertEquals(1, taps)
    }
}
