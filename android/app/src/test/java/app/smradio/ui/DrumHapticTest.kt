package app.smradio.ui

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The clicks of a drum under a finger, and its word that it has stopped. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-mdpi")
class DrumHapticTest {
    @get:Rule val compose = createComposeRule()
    private var clicks = 0
    private var stops = 0
    private val rows = mutableListOf<Int>()
    private val drum = LazyListState(DrumMath.firstFor(0, 60, wraps = true))
    private lateinit var scope: CoroutineScope

    private fun show() {
        val haptic = object : HapticFeedback { override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { clicks++ } }
        compose.setContent {
            scope = rememberCoroutineScope()
            CompositionLocalProvider(LocalHapticFeedback provides haptic) {
                Drum(60, 0, 40.dp, wraps = true, onValue = { rows += it }, Modifier.fillMaxWidth().testTag("drum"), state = drum, onStop = { stops++ }, now = { compose.mainClock.currentTime }) { v, _ -> Text("$v") }
            }
        }
        compose.waitForIdle()
    }

    @Test fun `as many clicks as rows, one stop`() {
        show()
        assertEquals("opened", 0 to 0, clicks to stops)
        compose.onNodeWithTag("drum").performTouchInput { swipeUp(durationMillis = 3_000) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(200)
        val passed = rows.size - 1
        assertTrue("$rows", passed >= 3 && rows.zipWithNext().all { (a, b) -> b == a + 1 })
        assertEquals(passed, clicks)
        assertEquals(1, stops)
    }

    @Test fun `what the app turns itself is silent, also after a finger`() {
        show()
        compose.onNodeWithTag("drum").performTouchInput { swipeUp(durationMillis = 3_000) }
        compose.waitForIdle()
        val before = clicks
        compose.runOnIdle { scope.launch { drum.animateScrollToItem(drum.firstVisibleItemIndex + 8) } }
        compose.waitForIdle()
        assertTrue(rows.size - 1 > before)
        assertEquals(before, clicks)
    }

    /** A Samsung with Android 14 takes the ticks of Android 14 and plays nothing for them. */
    @Test fun `the ticks go to the phone as the ones every phone plays`() {
        lateinit var view: View
        lateinit var haptic: HapticFeedback
        val rest = object : HapticFeedback { override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { clicks++ } }
        compose.setContent { CompositionLocalProvider(LocalHapticFeedback provides rest) { RetroTheme { view = LocalView.current; haptic = LocalHapticFeedback.current } } }
        fun sent(type: HapticFeedbackType): Int { compose.runOnIdle { haptic.performHapticFeedback(type) }; return shadowOf(view).lastHapticFeedbackPerformed() }
        assertEquals(HapticFeedbackConstants.CLOCK_TICK, sent(DRUM_TICK))
        assertEquals(HapticFeedbackConstants.CONTEXT_CLICK, sent(CHOICE_TICK))
        assertEquals("these two are not sent twice", 0, clicks)
        sent(HapticFeedbackType.LongPress)
        assertEquals("the others go as before", 1, clicks)
    }
}
