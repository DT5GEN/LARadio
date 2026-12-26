package app.smradio.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import app.smradio.playback.dsp.EqPreset
import app.smradio.playback.dsp.EqState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w411dp-h891dp")
class EqScreenTest {
    @get:Rule val compose = createComposeRule()

    private var changed: Pair<Boolean, List<Float>>? = null
    private var back = 0
    private val compared = mutableListOf<Boolean>()

    private fun show(state: EqState) = compose.setContent {
        EqScreen(state = state, onChange = { on, gains -> changed = on to gains }, onBack = { back++ }, onCompare = { compared += it })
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
        assertEquals(true to EqPreset.MORE_BASS.gains, changed)
    }

    @Test fun `each band shows its gain in decibels`() {
        show(EqState(enabled = true, gains = listOf(6f, 0f, 0f, 0f, -3.5f)))
        compose.onNodeWithText("+6,0").assertIsDisplayed()
        compose.onNodeWithText("-3,5").assertIsDisplayed()
    }

    @Test fun `back leaves the screen`() {
        show(EqState())
        compose.onNodeWithText("‹ НАЗАД").performClick()
        assertEquals(1, back)
    }

    @Test fun `under each fader its real frequency and a word`() {
        show(EqState())
        for (text in listOf("160", "400", "1.1k", "3k", "6.5k", "БАС", "НИЗ", "СЕРЕДИНА", "ГОЛОС", "ВЕРХ")) compose.onNodeWithText(text).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ru-w891dp-h411dp-land")
    fun `on the side everything down to "compare" is within reach`() {
        show(EqState())
        compose.onNodeWithText("СРАВНИТЬ").performScrollTo().assertIsDisplayed()
    }

    @Test fun `"compare" works for as long as it is held`() {
        show(EqState(enabled = true, gains = EqPreset.VOICE.gains))
        val button = compose.onNodeWithText("СРАВНИТЬ").performScrollTo()
        button.performTouchInput { down(center) }
        compose.runOnIdle { assertEquals(listOf(true), compared) }
        button.performTouchInput { up() }
        compose.runOnIdle { assertEquals(listOf(true, false), compared) }
    }

    @Test fun `EQ is lit only when it changes the sound`() {
        assertFalse("nothing is moved", EqState(enabled = true).works)
        assertFalse(EqState(enabled = false, gains = EqPreset.VOICE.gains).works)
        assertTrue(EqState(enabled = true, gains = EqPreset.VOICE.gains).works)
    }
}
