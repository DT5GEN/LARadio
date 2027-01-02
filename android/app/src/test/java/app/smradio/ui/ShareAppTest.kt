package app.smradio.ui

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import app.smradio.data.Settings
import app.smradio.data.ScanState
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** D-287: the line of the version, held, shares the app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w411dp-h891dp")
class ShareAppTest {
    @get:Rule val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val hint = "Удерживайте, чтобы поделиться приложением"
    private var opened = 0

    private fun show() {
        compose.setContent {
            SettingsScreen(
                settings = Settings(), sleepEnd = null, onQuality = {}, onBuffer = {}, onSleep = {}, onCrt = {}, onRecMode = {}, scan = ScanState(),
                onHealthScan = {}, onHideDead = {}, onScanNow = {}, onStopScan = {}, onDebug = {}, onOpenLog = {}, onShareLog = {}, onCountries = {},
                onAdmin = { opened++ }, onBack = {}, aiCount = 0, onAi = {},
            )
        }
        line().performScrollTo()
    }

    private fun line() = compose.onNodeWithText("Santa Monica Radio · v", substring = true)
    private fun tap(times: Int) = repeat(times) { line().performClick() }
    private fun hold() = line().performTouchInput { longClick() }

    /** what the window of the system was asked to send */
    private fun sent(): Intent? = shadowOf(app).nextStartedActivity?.let {
        assertEquals(Intent.ACTION_CHOOSER, it.action)
        it.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
    }

    @Test fun `held it offers the app with the link that is always the newest`() {
        show()
        compose.onNodeWithText(hint, substring = true).assertIsDisplayed()
        hold()
        val send = sent()!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("text/plain", send.type)
        assertEquals("Santa Monica Radio — бесплатное радио для Android\nhttps://github.com/DT5GEN/LARadio/releases/latest", send.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals(0, opened)
    }

    @Test fun `short touches work as they did and share nothing`() {
        show()
        tap(6)
        assertEquals(0, opened)
        tap(1)
        assertEquals(1, opened)
        assertNull(sent())
    }

    @Test fun `a long one is not counted and begins the count again`() {
        show()
        tap(6); hold()
        assertEquals(0, opened)
        tap(6)
        assertEquals(0, opened)
        tap(1)
        assertEquals(1, opened)
    }

    @Test fun `a screen reader hears what holding does`() {
        show()
        assertEquals(hint, line().fetchSemanticsNode().config[SemanticsActions.OnLongClick].label)
    }

    @Test fun `nothing to send with is no crash, every language has its words`() {
        shadowOf(app).checkActivities(true)
        shareApp(app)
        shadowOf(app).checkActivities(false)
        val words = listOf("ru", "en", "es", "pt", "uk", "kk").map { l ->
            shareApp(app.createConfigurationContext(Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(l)) }))
            sent()!!.getStringExtra(Intent.EXTRA_TEXT)!!.also { assertEquals(l, listOf("https://github.com/DT5GEN/LARadio/releases/latest"), it.lines().drop(1)) }
        }
        assertEquals(6, words.toSet().size)
    }
}
