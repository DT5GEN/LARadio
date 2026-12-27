package app.smradio.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import app.smradio.data.Station
import app.smradio.data.Stream
import app.smradio.playback.StationLink
import app.smradio.playback.rec.RecPress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The window of a station held long and the window of a shared one (D-228). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w411dp-h891dp")
class StationWindowsTest {
    @get:Rule val compose = createComposeRule()

    private val events = mutableListOf<String>()
    private val station = Station("rb-de-0123abcd", "Radio Eins", region = "de", genres = listOf("rock"), streams = listOf(Stream("https://x/a.mp3")))
    private val link = StationLink.of(station.id, "de", "From the link")

    private fun seen(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun shared(ui: SharedStationUi, now: SoundsNow = SoundsNow(null, null, null), favorite: Boolean = false, mine: Boolean = true) = compose.setContent {
        SharedStationWindow(ui, now, favorite, mine, { events += "play" }, { events += "heart" }, { events += "again" }, { events += "close" })
    }

    @Test fun `a row held long opens the window, a tap still plays`() {
        compose.setContent {
            CompositionLocalProvider(LocalStationHold provides { events += "held $it" }) { StationRow(station, false, false, { events += "play" }, { events += "heart" }, {}) }
        }
        compose.onNodeWithText("Radio Eins").performTouchInput { longClick() }
        compose.onNodeWithText("Radio Eins").performClick()
        compose.onNodeWithText("♡").performClick()
        compose.onNodeWithText("Radio Eins", useUnmergedTree = false).performSemanticsAction(SemanticsActions.OnLongClick)
        assertEquals(listOf("held rb-de-0123abcd", "play", "heart", "held rb-de-0123abcd"), events)
    }

    @Test fun `the window shares and keeps`() {
        compose.setContent { StationWindow(station, false, { events += "share" }, { events += "heart" }, { events += "close" }) }
        assertTrue(seen("Германия · Рок"))
        compose.onNodeWithText("ПОДЕЛИТЬСЯ СТАНЦИЕЙ").performClick()
        compose.onNodeWithText("♥ В ИЗБРАННОЕ").performClick()
        compose.onNodeWithText("ЗАКРЫТЬ").performClick()
        assertEquals(listOf("share", "heart", "close"), events)
    }

    @Test fun `a station of the listener's own says why it cannot be shared`() {
        compose.setContent { StationWindow(station.copy(id = "u-de-1"), true, {}, {}, {}) }
        compose.onAllNodesWithText("ПОДЕЛИТЬСЯ СТАНЦИЕЙ").assertCountEquals(0)
        assertTrue(seen("добавили сами"))
        assertTrue(seen("УБРАТЬ ИЗ ИЗБРАННОГО"))
    }

    @Test fun `a shared station with music and a recording behind it`() {
        shared(SharedStationUi(link, station), SoundsNow("KCRW", "kcrw", RecPress.Switched.SONG_GOES_ON))
        assertTrue(seen("Radio Eins"))
        assertTrue(seen("Сейчас играет KCRW"))
        assertTrue(seen("допишется"))
        assertTrue("nothing before a button", events.isEmpty())
        compose.onNodeWithText("ВКЛЮЧИТЬ").performClick()
        compose.onNodeWithText("♥ В ИЗБРАННОЕ").performClick()
        compose.onNodeWithText("НЕ СЕЙЧАС").performClick()
        assertEquals(listOf("play", "heart", "close"), events)
    }

    @Test fun `the station that plays already is not switched on again`() {
        shared(SharedStationUi(link, station), SoundsNow("Radio Eins", station.id, RecPress.Switched.SAVED_NOW))
        compose.onAllNodesWithText("ВКЛЮЧИТЬ").assertCountEquals(0)
        assertTrue(seen("уже играет"))
        assertTrue("the recording is in no danger", !seen("сохранится"))
    }

    @Test fun `while it is looked for its name is that of the link`() {
        shared(SharedStationUi(link, searching = true))
        assertTrue(seen("From the link"))
        compose.onAllNodesWithText("ВКЛЮЧИТЬ").assertCountEquals(0)
    }

    @Test fun `not found can be tried again`() {
        shared(SharedStationUi(link, missing = true))
        compose.onNodeWithText("ПОВТОРИТЬ").performClick()
        assertEquals(listOf("again"), events)
    }

    @Test fun `a favourite of a country that is not chosen says where it is`() {
        shared(SharedStationUi(link, station), favorite = true, mine = false)
        assertTrue(seen("нет в избранных"))
    }

    @Test fun `a spoiled link`() {
        shared(SharedStationUi(null))
        assertTrue(seen("испорчена"))
        compose.onAllNodesWithText("ПОВТОРИТЬ").assertCountEquals(0)
    }
}
