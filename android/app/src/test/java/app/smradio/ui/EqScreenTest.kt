package app.smradio.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.smradio.playback.dsp.EqState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The equaliser screen on the JVM (Robolectric, D-146): what the user taps reaches the ViewModel with the right values.
 * A plain Application, not the app's own: no services, network or player in a screen test.
 */
@RunWith(RobolectricTestRunner::class)
// a phone-sized screen: on the small default one the presets lie below the edge (D-146)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h891dp")
class EqScreenTest {
    @get:Rule val compose = createComposeRule()

    private var changed: Pair<Boolean, List<Float>>? = null
    private var back = 0

    private fun show(state: EqState) = compose.setContent {
        EqScreen(state = state, onChange = { on, gains -> changed = on to gains }, onBack = { back++ })
    }

    @Test fun `the switch turns the equaliser on and keeps the gains`() {
        val gains = listOf(1f, 0f, -2f, 0f, 3f)
        show(EqState(enabled = false, gains = gains))
        compose.onNodeWithText("○ ВЫКЛ").performClick()
        assertEquals(true to gains, changed)
    }

    @Test fun `a preset sets its five gains and turns the equaliser on`() {
        show(EqState(enabled = false))
        compose.onNodeWithText("Больше баса").performClick()
        assertEquals(true to listOf(6f, 3f, 0f, 0f, 0f), changed)
    }

    @Test fun `each band shows its gain in decibels`() {
        show(EqState(enabled = true, gains = listOf(6f, 0f, 0f, 0f, -3.5f)))
        compose.onNodeWithText("+6.0").assertIsDisplayed()
        compose.onNodeWithText("-3.5").assertIsDisplayed()
    }

    @Test fun `back leaves the screen`() {
        show(EqState())
        compose.onNodeWithText("‹ Назад").performClick()
        assertEquals(1, back)
    }
}
