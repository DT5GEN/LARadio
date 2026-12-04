package app.smradio.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * D-131: in the log 04.12 19:46–21:03 the paused app, folded away, used 0.7–1.0 s of CPU a minute, most of it on
 * its main thread — screen loops (clock, lyrics, marquee, CRT shader, progress) kept waking every 0.05–1 s with
 * nobody looking. They now sleep until the app is on screen again instead of polling.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OnScreenTest {
    @Test fun `on screen it goes straight on`() = runTest {
        var passed = false
        launch { MutableStateFlow(true).awaitOnScreen(); passed = true }
        runCurrent()
        assertTrue(passed)
    }

    @Test fun `folded away it waits, without polling, until the app is back`() = runTest {
        val visible = MutableStateFlow(false)
        var passed = false
        launch { visible.awaitOnScreen(); passed = true }
        runCurrent()
        assertFalse(passed)
        visible.value = true
        runCurrent()
        assertTrue(passed)
    }
}
