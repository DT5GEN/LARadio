package app.smradio.ui

import android.content.pm.ActivityInfo
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The window "send" does not turn over; without it the screen turns as before (D-260). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class UprightTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun `upright while it is open, free when it is closed`() {
        var open by mutableStateOf(false)
        compose.setContent { if (open) Upright() }
        fun wanted() = compose.activity.requestedOrientation.also { compose.waitForIdle() }
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, wanted())
        open = true; compose.waitForIdle()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, wanted())
        open = false; compose.waitForIdle()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, wanted())
    }
}
