package app.smradio.ui

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.IntRect
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * On some phones the bar of the system stays though it is told to go: then everything of ours stands under it. Where it
 * goes, and while it is only shown for a moment by a swipe, nothing moves.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-mdpi")
class SystemBarTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var view: View

    @Before fun anew() { SystemBar.stays = false }

    private enum class Cut(val rect: IntRect?) { NONE(null), LEFT(IntRect(10, 0, 50, 30)), MIDDLE(IntRect(172, 0, 212, 30)) }

    private fun show(cut: Cut) {
        compose.setContent {
            view = LocalView.current
            CompositionLocalProvider(LocalCameraRects provides listOfNotNull(cut.rect), LocalPhoneState provides PhoneState(87), LocalNow provides { 1_767_000_000_000L }) {
                UnderSystemBar {
                    WithClock(shown = true, brand = true) {
                        Column(Modifier.testTag("screen").fillMaxSize()) {
                            ScreenHeader("Записи", onBack = {})
                            Box(Modifier.topInset()) { Text("first") }
                        }
                    }
                }
            }
        }
        bar(0, cut)
    }

    private fun bar(high: Int, cut: Cut) {
        compose.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                view,
                WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(0, cut.rect?.bottom ?: 0, 0, 0))
                    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, high, 0, 0)).setVisible(WindowInsetsCompat.Type.statusBars(), high > 0).build(),
            )
        }
        compose.waitForIdle()
    }

    private fun places() = listOf(
        compose.onNodeWithTag("clock").getUnclippedBoundsInRoot(), compose.onNodeWithTag("brand").getUnclippedBoundsInRoot(),
        compose.onNodeWithText("Записи").getUnclippedBoundsInRoot(), compose.onNodeWithText("first").getUnclippedBoundsInRoot(),
    )

    private fun swiped(cut: Cut) {
        show(cut)
        val before = places()
        compose.mainClock.autoAdvance = false
        bar(36, cut)
        compose.mainClock.advanceTimeBy(SystemBar.STAYS_MS - 200)
        assertEquals("$cut, shown by a swipe", before, places())
        bar(0, cut)
        compose.mainClock.advanceTimeBy(SystemBar.STAYS_MS * 2)
        assertEquals("$cut, gone again", before, places())
        assertFalse(SystemBar.stays)
    }

    private fun stays(cut: Cut) {
        show(cut)
        val before = places()
        bar(36, cut)
        compose.mainClock.advanceTimeBy(SystemBar.STAYS_MS + 100)
        compose.waitForIdle()
        for (p in places()) assertTrue("$cut: $p lies under the bar", p.top.value >= 36)
        // not lower than it has to be: the camera is under the bar already
        assertEquals("$cut", 36f + CLOCK_TOP.value, compose.onNodeWithTag("clock").getUnclippedBoundsInRoot().top.value, 1f)
        assertEquals(36f, compose.onNodeWithText("first").getUnclippedBoundsInRoot().top.value - compose.onNodeWithText("Записи").getUnclippedBoundsInRoot().bottom.value, 60f)
        // hidden after all, everything is where it was
        bar(0, cut)
        assertEquals("$cut", before, places())
        // the phone is known now: it is not waited so long again
        bar(36, cut)
        compose.mainClock.advanceTimeBy(SystemBar.AGAIN_MS + 100)
        compose.waitForIdle()
        for (p in places()) assertTrue("$cut, again: $p", p.top.value >= 36)
    }

    @Test fun `shown by a swipe nothing moves`() = swiped(Cut.NONE)
    @Test fun `shown by a swipe nothing moves, the camera at the left`() = swiped(Cut.LEFT)
    @Test fun `shown by a swipe nothing moves, the camera in the middle`() = swiped(Cut.MIDDLE)
    @Test fun `it stays - our line stands under it`() = stays(Cut.NONE)
    @Test fun `it stays - our line stands under it, the camera at the left`() = stays(Cut.LEFT)
    @Test fun `it stays - our line stands under it, the camera in the middle`() = stays(Cut.MIDDLE)

    @Test fun `hidden, the screen is the same as without the rule`() {
        show(Cut.MIDDLE)
        assertEquals(0f, compose.onNodeWithTag("screen").getUnclippedBoundsInRoot().top.value, 0f)
        assertEquals(CLOCK_TOP.value, compose.onNodeWithTag("clock").getUnclippedBoundsInRoot().top.value, 0.5f)
    }

    /** Before Android 11 the room of the camera may be told as that of the bar. */
    @Test fun `is it seen - on an old phone the camera is not taken for the bar`() {
        assertTrue(SystemBar.seen(bar = 30, camera = 30, says = true, told = false))
        assertFalse(SystemBar.seen(bar = 30, camera = 30, says = false, told = false))
        assertTrue(SystemBar.seen(bar = 30, camera = 30, says = false, told = true))
        assertTrue(SystemBar.seen(bar = 36, camera = 30, says = false, told = false))
        assertTrue(SystemBar.seen(bar = 30, camera = 0, says = false, told = false))
        assertFalse(SystemBar.seen(bar = 0, camera = 30, says = true, told = true))
    }
}
