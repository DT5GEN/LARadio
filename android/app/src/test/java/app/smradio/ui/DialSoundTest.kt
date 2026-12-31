package app.smradio.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import app.smradio.clip.RecClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/** The dial of the looks is heard as an old receiver is: with the vibration, never without it, and not when the phone is to be silent (D-262). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "ru-w384dp-h832dp-mdpi")
class DialSoundTest {
    @get:Rule val compose = createComposeRule()
    private val felt = mutableListOf<HapticFeedbackType>()
    private val heard = mutableListOf<Boolean>()

    private fun turned(voice: DialVoice?) {
        val haptic = object : HapticFeedback { override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { felt += hapticFeedbackType } }
        compose.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides haptic) { GenreDial(rememberDial(List(9) { "NAME $it" }, 0), Modifier.testTag("dial"), voice = voice) }
        }
        compose.onNodeWithTag("dial").performTouchInput { down(center); for (i in 1..40) moveBy(Offset(-10f, 0f)); advanceEventTime(300); up() }
        compose.waitForIdle()
    }

    @Test fun `as many clicks as vibrations, the last one is that of standing still`() {
        turned { stop -> heard += stop }
        assertTrue("$felt", felt.size >= 4)
        assertEquals(felt.map { it == STOP_TICK }, heard)
        assertTrue(heard.last())
    }

    @Test fun `a dial without a voice only vibrates`() { turned(null); assertTrue(felt.size >= 4) }

    @Test fun `when the phone is to be silent nothing is played, otherwise not the same click twice`() {
        var quiet = true
        var now = 0L
        val played = mutableListOf<Int>()
        val sound = DialClickChoice({ quiet }, { now })
        fun turn(n: Int, stop: Boolean = false) = repeat(n) { sound.next(stop)?.let(played::add); now += 40 }
        turn(20); turn(1, stop = true)
        assertEquals(emptyList<Int>(), played)
        quiet = false; now += 5_000
        turn(20)
        assertTrue("$played", played.size == 20 && played.zipWithNext().all { (a, b) -> a != b } && played.toSet().size == DialClickChoice.TICKS)
        played.clear(); turn(1, stop = true)
        assertEquals(listOf(DialClickChoice.TICKS), played)
        // switched to silent: heard no longer than until the dial is touched again
        quiet = true; now += 5_000; played.clear(); turn(5)
        assertEquals(emptyList<Int>(), played)
    }

    @Test fun `the clicks are short, quieter than the key REC, the last one lower`() {
        val all = DialClickChoice.sounds
        assertEquals(DialClickChoice.TICKS + 1, all.size)
        val key = RecClick.sound.maxOf { abs(it.toInt()) }
        for (s in all) {
            assertTrue(s.size <= DialClickChoice.RATE * 40 / 1000)
            assertTrue("${s.maxOf { abs(it.toInt()) }} of $key", s.maxOf { abs(it.toInt()) } in 1_000..key)
            assertTrue(abs(s.last().toInt()) < 60)
        }
        fun crossings(s: ShortArray) = s.take(DialClickChoice.RATE / 100).zipWithNext().count { (a, b) -> (a < 0) != (b < 0) }
        assertTrue(all.dropLast(1).all { crossings(it) > crossings(all.last()) })
    }
}
