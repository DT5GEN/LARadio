package app.smradio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import app.smradio.text.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The languages do not fit into one line: the chosen one is in sight without a search. */
@RunWith(RobolectricTestRunner::class)
// real fonts: the default stand-in measures every text wrong
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w360dp-h800dp")
class LanguageRowTest {
    @get:Rule val compose = createComposeRule()

    private var language by mutableStateOf<Language?>(null)
    private var opened by mutableIntStateOf(0)
    private var names = emptyMap<String, Pair<String, String>>()

    private fun show() = compose.setContent {
        names = languageNames()
        key(opened) {
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { LookSettings(InterfaceLook(language = language, onLanguage = { language = it })) }
        }
    }

    private fun chip(l: Language?): DpRect = compose.onNodeWithText(if (l == null) "Как в телефоне" else names.getValue(l.tag).second).getUnclippedBoundsInRoot()
    private fun inSight(b: DpRect) = b.left.value >= 0 && b.right.value <= 360

    @Test fun `the chosen language is in sight when the settings are opened`() {
        show()
        for (l in listOf(null) + Language.entries) {
            compose.runOnIdle { language = l; opened++ }
            compose.waitForIdle()
            assertTrue("$l ${chip(l)}", inSight(chip(l)))
        }
        // the last one stands at the end, so the row has really moved
        assertTrue("${chip(null)}", chip(null).left.value < 0)
    }

    @Test fun `a press on a language that is seen moves nothing`() {
        show()
        val seen = Language.entries.last { inSight(chip(it)) }
        val before = chip(seen)
        compose.onNodeWithText(names.getValue(seen.tag).second).performClick()
        compose.waitForIdle()
        assertEquals(seen, language)
        assertEquals(before, chip(seen))
    }
}
