package app.smradio.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.smradio.skins.HeaderPhoto
import app.smradio.skins.HeaderSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "The authors of the photos" in the settings: hundreds of rows, only those in view are made. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w411dp-h891dp")
class PhotoCreditsScreenTest {
    @get:Rule val compose = createComposeRule()

    private val credits = (0 until 280).map { HeaderPhoto("t$it", "Place $it", "u$it", "https://c/$it", "Ann", "CC0") }
    private val opened = mutableListOf<String>()
    private val uris = object : UriHandler {
        override fun openUri(uri: String) { opened += uri }
    }

    // the settings are one scrolling column, as on the real screen
    @Before fun openList() {
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides uris) {
                Column(androidx.compose.ui.Modifier.verticalScroll(rememberScrollState())) {
                    HeaderSkinSettings(HeaderSkinUi(HeaderSkin.POLAROID, credits = credits), onSkin = {})
                }
            }
        }
        compose.onNodeWithText("280", substring = true).performClick()
    }

    @Test fun `only the rows in view are made`() {
        val rows = compose.onAllNodesWithText("Ann, CC0", substring = true).fetchSemanticsNodes().size
        assertTrue("$rows rows", rows in 5..60)
    }

    @Test fun `the last photo is reached and opens its page`() {
        val last = hasText("Place 279 — Ann, CC0")
        compose.onNodeWithTag(PHOTO_CREDITS).performScrollToNode(last)
        compose.onNode(last).performClick()
        assertEquals(listOf("https://c/279"), opened)
    }
}
