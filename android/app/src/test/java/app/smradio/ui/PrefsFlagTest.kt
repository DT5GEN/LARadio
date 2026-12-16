package app.smradio.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A yes/no of the player kept in the app's private preferences between launches (the shuffle switch, D-126). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PrefsFlagTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test fun `a switch never set is off`() = assertFalse(PrefsFlag(context, "flag-test", "never").get())

    @Test fun `a switch keeps its position for the next launch`() {
        PrefsFlag(context, "flag-test", "shuffle").set(true)
        assertTrue(PrefsFlag(context, "flag-test", "shuffle").get())
        PrefsFlag(context, "flag-test", "shuffle").set(false)
        assertFalse(PrefsFlag(context, "flag-test", "shuffle").get())
    }
}
