package app.smradio.ui

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.test.ext.junit.rules.ActivityScenarioRule
import app.smradio.playback.rec.RecState
import org.robolectric.RuntimeEnvironment

internal typealias ActivityRule = AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>

/**
 * A phone that is really turned: the activity is destroyed and made anew with its saved state, as on the phone, and the
 * screen stands in the frame of that orientation ([PortraitScaffold], [LandscapeShell]) as in [AppRoot].
 */
internal class TurnedActivity(private val compose: ActivityRule, private val screen: @Composable (activity: ComponentActivity, landscape: Boolean) -> Unit) {
    /** without the frames: the car screen has none */
    var framed = true

    fun open() {
        compose.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
                val body: @Composable () -> Unit = { screen(activity, landscape) }
                if (!framed) body() else if (landscape) Shell(body) else PortraitScaffold(bottomBar = {}, content = body)
            }
        }
    }

    fun turn(landscape: Boolean) {
        val before = compose.activity
        RuntimeEnvironment.setQualifiers(if (landscape) "ru-w832dp-h384dp-land" else "ru-w384dp-h832dp-port")
        compose.activityRule.scenario.recreate()
        check(compose.activity !== before) { "the activity was not made anew" }
        open()
    }

    @Composable private fun Shell(content: @Composable () -> Unit) = LandscapeShell(
        ui = PlayerUi(stationId = "s", stationName = "Station"), eqOn = false, rec = RecState(), onRec = {}, canBack = true, onBack = {},
        onToggle = {}, onGoLive = null, onPrev = {}, onNext = {}, onEq = {}, onSettings = {}, onCar = {}, onRecs = {}, onOfficial = {}, content = content,
    )
}
