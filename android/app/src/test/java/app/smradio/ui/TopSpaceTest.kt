package app.smradio.ui

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import app.smradio.data.Catalog
import app.smradio.data.Region
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The room of the camera is kept once, by the screens themselves (the frame around them must not add it again). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-mdpi")
class TopSpaceTest {
    @get:Rule val compose = createComposeRule()

    /** A phone with a camera 30 dp deep at the top and a gesture bar of 24 dp at the bottom; the status bar is hidden. */
    private fun show(panel: Boolean = true, keyboard: Int = 0, content: @Composable () -> Unit) {
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            PortraitScaffold(bottomBar = { if (panel) Box(Modifier.testTag("panel").fillMaxWidth().navigationBarsPadding().height(200.dp)) }, content = content)
        }
        compose.runOnUiThread {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(0, 30, 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 24))
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard))
                .build()
            // straight to the content: the window itself would take the bars away from it
            ViewCompat.dispatchApplyWindowInsets(view, insets)
        }
        compose.waitForIdle()
    }

    @Test fun `the first line of the home screen stands at the very top, beside the camera`() {
        show {
            HomeScreen(
                catalog = Catalog(), regions = listOf(Region("ua", nameRu = "Украина")), regionId = "ua", onRegion = {},
                favorites = emptySet(), currentId = null, landscape = false, onGenre = {}, onSettings = {}, onCar = {}, onRecs = {},
                onCountries = {}, onPlay = { _, _ -> }, onFavorite = {}, onOfficial = {},
            )
        }
        val top = compose.onNodeWithText("LIVE", substring = true).getUnclippedBoundsInRoot().top
        assertTrue("the tagline at $top", top < 20.dp)
    }

    @Test fun `a screen that keeps the room of the camera keeps it once`() {
        show { Box(Modifier.fillMaxSize().topInset()) { Text("first") } }
        assertEquals(30f, compose.onNodeWithText("first").getUnclippedBoundsInRoot().top.value, 0.5f)
    }

    @Test fun `without the panel the content reaches the gesture bar`() {
        show(panel = false) { Box(Modifier.testTag("content").fillMaxSize()) }
        assertEquals(808f, compose.onNodeWithTag("content").getUnclippedBoundsInRoot().bottom.value, 0.5f)
    }

    @Test fun `the keyboard is not counted twice with the panel`() {
        show(keyboard = 300) { Box(Modifier.testTag("content").fillMaxSize().imePadding()) { Box(Modifier.testTag("above").fillMaxSize()) } }
        assertEquals("right over the keyboard", 832f - 300, compose.onNodeWithTag("above").getUnclippedBoundsInRoot().bottom.value, 0.5f)
    }

    @Test fun `the content ends at the panel and the panel reaches the bottom`() {
        show { Box(Modifier.testTag("content").fillMaxSize()) }
        val root = compose.onRoot().getUnclippedBoundsInRoot()
        val panel = compose.onNodeWithTag("panel").getUnclippedBoundsInRoot()
        val content = compose.onNodeWithTag("content").getUnclippedBoundsInRoot()
        assertEquals(root.bottom.value - 224, panel.top.value, 0.5f)
        assertEquals(panel.top.value, content.bottom.value, 0.5f)
        assertEquals(root.right.value, content.right.value, 0.5f)
    }
}
