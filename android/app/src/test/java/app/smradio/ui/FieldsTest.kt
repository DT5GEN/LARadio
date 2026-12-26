package app.smradio.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.smradio.R
import app.smradio.ai.AiConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The fields to type in, and the screen behind a window. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w411dp-h891dp")
class FieldsTest {
    @get:Rule val compose = createComposeRule()
    private val added = mutableListOf<String>()
    private fun str(id: Int) = RuntimeEnvironment.getApplication().getString(id)
    private val key get() = compose.onNode(hasSetTextAction() and hasText(str(R.string.ai_key)))

    private fun ai(restoration: StateRestorationTester? = null) {
        val screen: @androidx.compose.runtime.Composable () -> Unit = {
            AiServicesScreen(AiConfig(), emptyMap(), { _, _, k, _, _, _ -> added += k; null }, {}, { _, _ -> }, {}, {}, {}, {}, {})
        }
        if (restoration != null) restoration.setContent(screen) else compose.setContent(screen)
    }

    @Test fun `the key is added as typed, and the note about it stays when the fields are cleared`() {
        ai()
        key.performScrollTo().performTextInput("sk-test-123")
        compose.onNodeWithText(str(R.string.ai_add)).performScrollTo().performClick()
        assertEquals(listOf("sk-test-123"), added)
        compose.onNodeWithText(str(R.string.ai_added)).assertExists()
    }

    @Test fun `the key is a password, not a text on the screen`() {
        ai()
        key.performScrollTo().performTextInput("sk-test-123")
        assertTrue(key.fetchSemanticsNode().config.contains(SemanticsProperties.Password))
        val shown = key.fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
        assertTrue(shown, "sk-test" !in shown)
    }

    @Test fun `the key is not written into the saved state of the screen`() {
        val restoration = StateRestorationTester(compose)
        ai(restoration)
        key.performScrollTo().performTextInput("sk-test-123")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText(str(R.string.ai_add)).performScrollTo().performClick()
        assertEquals(listOf(""), added)
    }

    @Test fun `the screen behind knows of an open window`() {
        val backdrop = Backdrop()
        var open by mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(LocalBackdrop provides backdrop) {
                if (open) RetroDialog(onDismissRequest = { open = false }, confirmButton = { Text("ok") }, title = { Text("window") })
            }
        }
        assertEquals(false, backdrop.covered)
        open = true
        compose.onNodeWithText("window").assertExists()
        assertEquals(true, backdrop.covered)
        open = false
        compose.waitForIdle()
        assertEquals(false, backdrop.covered)
    }
}
